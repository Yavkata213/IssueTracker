package me.yavor.issuetracker.data.services.attachment;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.AttachmentResponse;
import me.yavor.issuetracker.data.entities.issue.Attachment;
import me.yavor.issuetracker.data.entities.issue.Issue;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.SectionAuditAction;
import me.yavor.issuetracker.data.repositories.issue.AttachmentRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueDescriptionVersionRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.data.services.issue.IssueService;
import me.yavor.issuetracker.data.services.section.SectionAccess;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The files of an issue: file cards (shown above the description) and pictures (shown inside it, referred to by the
 * description). Uploading and deleting need {@code issue.edit}; anyone who sees the section can download.
 */
@Service
@RequiredArgsConstructor
public class AttachmentService {
    static final String NOT_FOUND = "File not found.";
    /**
     * A picture is uploaded before the description that shows it is saved, and descriptions are saved as a whole
     * (the last save wins). A picture newer than this is therefore kept even when the saved description does not
     * show it yet; an older one that no description shows is deleted.
     */
    private static final Duration UNUSED_PICTURE_GRACE = Duration.ofMinutes(10);
    private static final String AUDIT_FIELD = "attachment";

    private final AttachmentRepository attachmentRepository;
    private final IssueDescriptionVersionRepository issueDescriptionVersionRepository;
    private final AttachmentStore attachmentStore;
    private final IssueRepository issueRepository;
    private final SectionAccess sectionAccess;
    private final LockedExecutor lockedExecutor;
    private final AuditLogService auditLogService;

    /**
     * Checks the permission, then the file (type, real content, size), before anything is locked or written. Needs
     * {@code issue.edit}; it is checked again under the lock, which has the last word.
     */
    public AttachmentResponse upload(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, MultipartFile file,
                                     boolean inline) {
        sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.ISSUE_EDIT);

        CheckedFile checked = AttachmentFileCheck.check(file, inline);

        return lockedExecutor.executeInTransaction(Issue.class, issueId, () -> {
            sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.ISSUE_EDIT);

            requireIssue(workspaceId, sectionId, issueId);

            Attachment attachment = new Attachment();
            attachment.setWorkspaceId(workspaceId);
            attachment.setIssueId(issueId);
            attachment.setUploadedBy(userId);
            attachment.setFileName(checked.fileName());
            attachment.setContentType(checked.contentType());
            attachment.setSizeBytes(checked.content().length);
            attachment.setInline(inline);

            attachmentRepository.saveAndFlush(attachment);
            attachmentStore.save(workspaceId, attachment.getId(), checked.content());

            auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.ATTACHMENT_ADDED,
                    AuditTargetType.ISSUE, issueId, AUDIT_FIELD, null, describe(attachment));

            return AttachmentResponse.of(attachment, sectionId);
        });
    }

    /**
     * Deletes a file card. A picture is removed by taking it out of the description (it is deleted when the description
     * is saved), so it is not found here. Needs {@code issue.edit}.
     */
    public void delete(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, UUID attachmentId) {
        lockedExecutor.runInTransaction(Issue.class, issueId, () -> {
            sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.ISSUE_EDIT);

            requireIssue(workspaceId, sectionId, issueId);

            Attachment attachment = requireAttachment(workspaceId, issueId, attachmentId);

            if (attachment.isInline()) {
                throw new ResourceNotFoundException(NOT_FOUND);
            }

            attachmentRepository.delete(attachment);

            auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.ATTACHMENT_DELETED,
                    AuditTargetType.ISSUE, issueId, AUDIT_FIELD, describe(attachment), null);
        });
    }

    /** The bytes of a file. Needs only that the user sees the section. */
    @Transactional(readOnly = true)
    public AttachmentContent content(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, UUID attachmentId) {
        sectionAccess.requireVisible(userId, workspaceId, sectionId);

        requireIssue(workspaceId, sectionId, issueId);

        Attachment attachment = requireAttachment(workspaceId, issueId, attachmentId);

        return new AttachmentContent(attachment.getFileName(), attachment.getContentType(), attachment.isInline(),
                attachmentStore.load(workspaceId, attachment.getId()));
    }

    /** The files of an issue, oldest first. The caller has checked that the user sees the section. */
    @Transactional(readOnly = true)
    public List<AttachmentResponse> list(UUID workspaceId, UUID sectionId, UUID issueId) {
        return attachmentRepository.findByIssueIdAndWorkspaceIdOrderByCreatedAtAscIdAsc(issueId, workspaceId).stream()
                .map(attachment -> AttachmentResponse.of(attachment, sectionId))
                .toList();
    }

    /**
     * Called when a description is saved, under the lock of the issue and in its transaction. Every picture the
     * description shows must be a picture of this issue; pictures it no longer shows are deleted once they are
     * older than the grace period, unless a kept version of the description shows them.
     *
     * @param shownIds the attachment ids of the {@code image} nodes of the new description
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void applyDescriptionPictures(UUID workspaceId, UUID issueId, Set<UUID> shownIds) {
        List<Attachment> pictures = attachmentRepository.findByIssueIdAndWorkspaceIdAndInlineTrue(issueId, workspaceId);

        Set<UUID> ownIds = pictures.stream().map(Attachment::getId).collect(Collectors.toUnmodifiableSet());

        if (!ownIds.containsAll(shownIds)) {
            throw new InvalidInputException("A picture in the text is not available.", "description");
        }

        LocalDateTime cutoff = DateUtils.now().minus(UNUSED_PICTURE_GRACE);

        // A picture that a kept version of the description shows stays, so the version can be restored.
        Set<UUID> keptByVersions = Set.copyOf(issueDescriptionVersionRepository.pictureIdsOf(issueId, workspaceId));

        List<Attachment> unused = pictures.stream()
                .filter(picture -> !shownIds.contains(picture.getId()) && !keptByVersions.contains(picture.getId())
                        && picture.getCreatedAt().isBefore(cutoff))
                .toList();

        attachmentRepository.deleteAll(unused);
    }

    private void requireIssue(UUID workspaceId, UUID sectionId, UUID issueId) {
        if (issueRepository.findByIdAndSectionIdAndWorkspaceId(issueId, sectionId, workspaceId).isEmpty()) {
            throw new ResourceNotFoundException(IssueService.NOT_FOUND);
        }
    }

    private Attachment requireAttachment(UUID workspaceId, UUID issueId, UUID attachmentId) {
        return attachmentRepository.findByIdAndIssueIdAndWorkspaceId(attachmentId, issueId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));
    }

    /** Short facts for the audit log: never the file name, which is user content. */
    private static Map<String, Object> describe(Attachment attachment) {
        return Map.of("contentType", attachment.getContentType(), "sizeBytes", attachment.getSizeBytes(),
                "inline", attachment.isInline());
    }
}
