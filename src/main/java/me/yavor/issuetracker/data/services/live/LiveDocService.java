package me.yavor.issuetracker.data.services.live;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.issue.Issue;
import me.yavor.issuetracker.data.entities.issue.IssueDocUpdate;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.repositories.issue.IssueDocUpdateRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueRepository;
import me.yavor.issuetracker.data.services.issue.IssueService;
import me.yavor.issuetracker.data.services.issue.IssueUpdateService;
import me.yavor.issuetracker.data.services.section.SectionAccess;
import me.yavor.issuetracker.data.services.section.SectionPermissions;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.UUID;

/**
 * The storage side of the live description. The updates are Yjs bytes that only the browsers understand: they are
 * stored and handed on, never read. What is checked here is who may write, how big it is, and the JSON copy of
 * the text (the one the REST API serves), which goes through the same checks as any description.
 */
@Service
@RequiredArgsConstructor
class LiveDocService {
    static final int MAX_UPDATE_BYTES = 1024 * 1024;
    /** The whole log of one issue. A client replaces it by one update now and then, so it stays far below this. */
    static final long MAX_LOG_BYTES = 16L * 1024 * 1024;
    private static final String FIELD = "update";

    private final IssueDocUpdateRepository issueDocUpdateRepository;
    private final IssueRepository issueRepository;
    private final SectionAccess sectionAccess;
    private final IssueUpdateService issueUpdateService;
    private final JsonMapper jsonMapper;

    /** Everything stored for the issue. Needs only that the user sees the section. */
    @Transactional(readOnly = true)
    public LiveDocState load(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId) {
        SectionPermissions access = sectionAccess.requireVisible(userId, workspaceId, sectionId);

        Issue issue = requireIssue(workspaceId, sectionId, issueId);

        List<byte[]> updates = issueDocUpdateRepository.findByIssueIdAndWorkspaceIdOrderBySeqAsc(issueId, workspaceId)
                .stream()
                .map(IssueDocUpdate::getContent)
                .toList();

        long newest = issueDocUpdateRepository.newestSeq(issueId, workspaceId);

        String description = updates.isEmpty()
                ? issue.getDescription()
                : null;

        return new LiveDocState(updates, newest, access.keys().contains(PermissionKey.ISSUE_EDIT.key()), description);
    }

    /** Stores an update and returns its number. Needs {@code issue.edit}. */
    @Transactional
    public long append(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, byte[] update) {
        requireEditable(userId, workspaceId, sectionId, issueId);
        requireSize(update);

        if (issueDocUpdateRepository.totalBytes(issueId, workspaceId) + update.length > MAX_LOG_BYTES) {
            throw new InvalidInputException("The text of this issue is too large.", FIELD);
        }

        return store(workspaceId, issueId, update);
    }

    /**
     * Replaces the updates up to {@code upTo} by one update holding the whole state the client has. Clients only
     * send what they have fully applied, and every update they know of is numbered, so nothing newer is lost.
     * Needs {@code issue.edit}.
     */
    @Transactional
    public void compact(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, long upTo, byte[] state) {
        requireEditable(userId, workspaceId, sectionId, issueId);
        requireSize(state);

        long newest = issueDocUpdateRepository.newestSeq(issueId, workspaceId);

        issueDocUpdateRepository.deleteUpTo(issueId, workspaceId, Math.min(upTo, newest));

        store(workspaceId, issueId, state);
    }

    /**
     * Saves the JSON copy of the text. It is checked like any description (known nodes, safe links, pictures of
     * this issue) and needs {@code issue.edit}; a refusal is the same {@code InvalidInputException}.
     */
    public void saveSnapshot(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, JsonNode text) {
        ObjectNode change = jsonMapper.createObjectNode();

        // An empty text is sent as null: the description is cleared.
        if (text == null || text.isNull()) {
            change.putNull("description");
        } else {
            change.set("description", text);
        }

        issueUpdateService.update(userId, workspaceId, sectionId, issueId, change);
    }

    private long store(UUID workspaceId, UUID issueId, byte[] content) {
        IssueDocUpdate update = new IssueDocUpdate();
        update.setWorkspaceId(workspaceId);
        update.setIssueId(issueId);
        update.setContent(content);

        return issueDocUpdateRepository.saveAndFlush(update).getSeq();
    }

    private void requireEditable(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId) {
        sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.ISSUE_EDIT);

        requireIssue(workspaceId, sectionId, issueId);
    }

    private Issue requireIssue(UUID workspaceId, UUID sectionId, UUID issueId) {
        return issueRepository.findByIdAndSectionIdAndWorkspaceId(issueId, sectionId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException(IssueService.NOT_FOUND));
    }

    private static void requireSize(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_UPDATE_BYTES) {
            throw new InvalidInputException("The update is not valid.", FIELD);
        }
    }
}
