package me.yavor.issuetracker.data.services.issue;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.issue.Issue;
import me.yavor.issuetracker.data.entities.issue.IssueDescriptionVersion;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.DescriptionVersionSource;
import me.yavor.issuetracker.data.enums.SectionAuditAction;
import me.yavor.issuetracker.data.repositories.issue.IssueDescriptionVersionRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueDocUpdateRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The writes of the description history, each one a transaction. The callers (IssueVersionService, the scheduler)
 * hold the lock of the issue, so reading the newest version and writing the next one cannot interleave.
 */
@Service
@RequiredArgsConstructor
class IssueVersionStore {
    private static final String AUDIT_FIELD = "description";

    private final IssueRepository issueRepository;
    private final IssueDescriptionVersionRepository issueDescriptionVersionRepository;
    private final IssueDocUpdateRepository issueDocUpdateRepository;
    private final AuditLogService auditLogService;
    private final JsonMapper jsonMapper;

    /**
     * Saves the current description as a version unless there is none or it equals the newest version.
     *
     * @return whether a version was written
     */
    @Transactional
    public boolean saveIfChanged(UUID workspaceId, UUID issueId, UUID userId, DescriptionVersionSource source) {
        Issue issue = issueRepository.findByIdAndWorkspaceId(issueId, workspaceId).orElse(null);

        if (issue == null || issue.getDescription() == null) {
            return false;
        }

        JsonNode current = jsonMapper.readTree(issue.getDescription());

        boolean unchanged = issueDescriptionVersionRepository
                .findFirstByIssueIdAndWorkspaceIdOrderByCreatedAtDescIdDesc(issueId, workspaceId)
                .map(newest -> jsonMapper.readTree(newest.getContent()).equals(current))
                .orElse(false);

        if (unchanged) {
            return false;
        }

        IssueDescriptionVersion version = new IssueDescriptionVersion();
        version.setWorkspaceId(workspaceId);
        version.setIssueId(issueId);
        version.setContent(jsonMapper.writeValueAsString(current));
        version.setAttachmentIds(List.copyOf(RichTextCheck.imageIds(current)));
        version.setSource(source);
        version.setCreatedBy(userId);

        issueDescriptionVersionRepository.save(version);

        return true;
    }

    /** After a restore: the live text starts again from the restored JSON, and the restore is audited. */
    @Transactional
    public void afterRestore(UUID workspaceId, UUID sectionId, UUID issueId, UUID userId, UUID versionId) {
        issueDocUpdateRepository.deleteAllOf(issueId, workspaceId);

        // Only the id of the version: never the text.
        auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.DESCRIPTION_RESTORED,
                AuditTargetType.ISSUE, issueId, AUDIT_FIELD, null, Map.of("versionId", versionId.toString()));
    }

    /** Deletes the versions older than the retention. */
    @Transactional
    public int deleteOlderThan(Duration retention) {
        return issueDescriptionVersionRepository.deleteOlderThan(DateUtils.now().minus(retention));
    }
}
