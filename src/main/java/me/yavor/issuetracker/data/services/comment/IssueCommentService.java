package me.yavor.issuetracker.data.services.comment;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.CommentResponse;
import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;
import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.entities.issue.Issue;
import me.yavor.issuetracker.data.entities.issue.IssueComment;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.SectionAuditAction;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueCommentRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.data.services.issue.IssueService;
import me.yavor.issuetracker.data.services.section.SectionAccess;
import me.yavor.issuetracker.utils.exceptions.impl.business.ForbiddenException;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The comments of an issue: plain text, replies one level deep. Anyone who sees the section reads them; writing
 * needs {@code issue.comment}; only the author edits or deletes. Every change takes the lock of the issue, because
 * deleting depends on whether replies exist.
 */
@Service
@RequiredArgsConstructor
public class IssueCommentService {
    static final String COMMENT_NOT_FOUND = "Comment not found.";
    private static final String PARENT_NOT_FOUND = "The comment you answer no longer exists.";
    private static final String NOT_AUTHOR = "You can only change your own comments.";
    private static final String FIELD = "body";

    private final IssueCommentRepository issueCommentRepository;
    private final IssueRepository issueRepository;
    private final UserRepository userRepository;
    private final SectionAccess sectionAccess;
    private final AuditLogService auditLogService;
    private final LockedExecutor lockedExecutor;

    /** The comments of an issue, oldest first. The caller has checked that the user sees the section. */
    @Transactional(readOnly = true)
    public List<CommentResponse> list(UUID workspaceId, UUID issueId) {
        List<IssueComment> comments = issueCommentRepository
                .findByIssueIdAndWorkspaceIdOrderByCreatedAtAscIdAsc(issueId, workspaceId);

        Set<UUID> authorIds = new HashSet<>();

        for (IssueComment comment : comments) {
            if (comment.getAuthorId() != null && comment.getDeletedAt() == null) {
                authorIds.add(comment.getAuthorId());
            }
        }

        Map<UUID, UserSummaryResponse> authors = new HashMap<>();

        for (User user : userRepository.findAllById(authorIds)) {
            authors.put(user.getId(), new UserSummaryResponse(user.getId(), user.getEmail(), user.getDisplayName(),
                    user.getAvatarUrl()));
        }

        return comments.stream()
                .map(comment -> toResponse(comment, authors.get(comment.getAuthorId())))
                .toList();
    }

    /** Adds a comment, or a reply: a reply to a reply is stored under the top-level comment. Needs issue.comment. */
    public CommentResponse add(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, String text,
                               UUID parentCommentId) {
        String body = cleanBody(text);

        return lockedExecutor.executeInTransaction(Issue.class, issueId, () -> {
            sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.ISSUE_COMMENT);

            requireIssue(workspaceId, sectionId, issueId);

            UUID topLevelId = null;

            if (parentCommentId != null) {
                IssueComment parent = issueCommentRepository
                        .findByIdAndIssueIdAndWorkspaceId(parentCommentId, issueId, workspaceId)
                        .filter(found -> found.getDeletedAt() == null)
                        .orElseThrow(() -> new ResourceNotFoundException(PARENT_NOT_FOUND));

                topLevelId = parent.getParentCommentId() == null
                        ? parent.getId()
                        : parent.getParentCommentId();
            }

            IssueComment comment = new IssueComment();
            comment.setWorkspaceId(workspaceId);
            comment.setIssueId(issueId);
            comment.setAuthorId(userId);
            comment.setParentCommentId(topLevelId);
            comment.setBody(body);

            issueCommentRepository.saveAndFlush(comment);

            audit(workspaceId, sectionId, userId, SectionAuditAction.COMMENT_ADDED, comment.getId());

            return toResponse(comment, authorOf(userId));
        });
    }

    /** Changes the text of the author's own comment. Needs issue.comment. */
    public CommentResponse edit(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, UUID commentId,
                                String text) {
        String body = cleanBody(text);

        return lockedExecutor.executeInTransaction(Issue.class, issueId, () -> {
            sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.ISSUE_COMMENT);

            requireIssue(workspaceId, sectionId, issueId);

            IssueComment comment = requireOwn(userId, workspaceId, issueId, commentId);

            if (!body.equals(comment.getBody())) {
                comment.setBody(body);
                comment.setEditedAt(DateUtils.now());

                issueCommentRepository.saveAndFlush(comment);

                audit(workspaceId, sectionId, userId, SectionAuditAction.COMMENT_EDITED, commentId);
            }

            return toResponse(comment, authorOf(userId));
        });
    }

    /**
     * Deletes the author's own comment. A top-level comment that has replies stays as "Comment deleted" so the
     * replies keep their place; anything else is removed (and a deleted parent that loses its last reply with it).
     * Needs only that the user sees the section: someone who lost the right to comment may still remove their text.
     */
    public void delete(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, UUID commentId) {
        lockedExecutor.runInTransaction(Issue.class, issueId, () -> {
            sectionAccess.requireVisible(userId, workspaceId, sectionId);

            requireIssue(workspaceId, sectionId, issueId);

            IssueComment comment = requireOwn(userId, workspaceId, issueId, commentId);

            boolean hasReplies = comment.getParentCommentId() == null
                    && issueCommentRepository.countByParentCommentIdAndWorkspaceId(commentId, workspaceId) > 0;

            if (hasReplies) {
                comment.setBody("");
                comment.setDeletedAt(DateUtils.now());

                issueCommentRepository.saveAndFlush(comment);
            } else {
                removeWithEmptiedParent(comment, issueId, workspaceId);
            }

            audit(workspaceId, sectionId, userId, SectionAuditAction.COMMENT_DELETED, commentId);
        });
    }

    private void removeWithEmptiedParent(IssueComment comment, UUID issueId, UUID workspaceId) {
        UUID parentId = comment.getParentCommentId();

        issueCommentRepository.delete(comment);
        issueCommentRepository.flush();

        if (parentId == null) {
            return;
        }

        IssueComment parent = issueCommentRepository.findByIdAndIssueIdAndWorkspaceId(parentId, issueId, workspaceId).orElse(null);

        if (parent != null && parent.getDeletedAt() != null
                && issueCommentRepository.countByParentCommentIdAndWorkspaceId(parentId, workspaceId) == 0) {
            issueCommentRepository.delete(parent);
        }
    }

    private IssueComment requireOwn(UUID userId, UUID workspaceId, UUID issueId, UUID commentId) {
        IssueComment comment = issueCommentRepository.findByIdAndIssueIdAndWorkspaceId(commentId, issueId, workspaceId)
                .filter(found -> found.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException(COMMENT_NOT_FOUND));

        if (!userId.equals(comment.getAuthorId())) {
            throw new ForbiddenException(NOT_AUTHOR);
        }

        return comment;
    }

    private void requireIssue(UUID workspaceId, UUID sectionId, UUID issueId) {
        if (issueRepository.findByIdAndSectionIdAndWorkspaceId(issueId, sectionId, workspaceId).isEmpty()) {
            throw new ResourceNotFoundException(IssueService.NOT_FOUND);
        }
    }

    private void audit(UUID workspaceId, UUID sectionId, UUID userId, SectionAuditAction action, UUID commentId) {
        // The text is user content and never goes into the log.
        auditLogService.sectionEvent(workspaceId, sectionId, userId, action, AuditTargetType.COMMENT, commentId);
    }

    private UserSummaryResponse authorOf(UUID userId) {
        User user = userRepository.findById(userId).orElseThrow();

        return new UserSummaryResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getAvatarUrl());
    }

    private static String cleanBody(String text) {
        String body = text == null
                ? ""
                : text.strip();

        if (body.isEmpty()) {
            throw new InvalidInputException("Comment is required.", FIELD);
        }

        return body;
    }

    private static CommentResponse toResponse(IssueComment comment, UserSummaryResponse author) {
        boolean isDeleted = comment.getDeletedAt() != null;
        UserSummaryResponse shownAuthor = isDeleted
                ? null
                : author;

        return new CommentResponse(comment.getId(), comment.getIssueId(), shownAuthor, comment.getParentCommentId(),
                comment.getBody(), DateUtils.toInstant(comment.getCreatedAt()), DateUtils.toInstant(comment.getEditedAt()),
                DateUtils.toInstant(comment.getDeletedAt()));
    }
}
