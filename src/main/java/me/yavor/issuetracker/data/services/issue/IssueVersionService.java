package me.yavor.issuetracker.data.services.issue;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.DescriptionVersionDetailResponse;
import me.yavor.issuetracker.data.dtos.issue.DescriptionVersionPageResponse;
import me.yavor.issuetracker.data.dtos.issue.DescriptionVersionResponse;
import me.yavor.issuetracker.data.dtos.issue.VersionAuthorResponse;
import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.entities.issue.Issue;
import me.yavor.issuetracker.data.entities.issue.IssueDescriptionVersion;
import me.yavor.issuetracker.data.enums.DescriptionVersionSource;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueDescriptionVersionRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueRepository;
import me.yavor.issuetracker.data.services.live.LiveDocNotifier;
import me.yavor.issuetracker.data.services.section.SectionAccess;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The version history of a description: saving versions (for the live text), reading the history and restoring an
 * old version. Anyone who sees the section reads; restoring needs {@code issue.edit}.
 */
@Service
@RequiredArgsConstructor
public class IssueVersionService {
    static final String NOT_FOUND = "Version not found.";
    private static final int DEFAULT_PAGE_SIZE = 30;
    private static final int MAX_PAGE_SIZE = 100;

    private final IssueVersionStore issueVersionStore;
    private final IssueDescriptionVersionRepository issueDescriptionVersionRepository;
    private final IssueRepository issueRepository;
    private final UserRepository userRepository;
    private final SectionAccess sectionAccess;
    private final IssueUpdateService issueUpdateService;
    private final LockedExecutor lockedExecutor;
    private final LiveDocNotifier liveDocNotifier;
    private final JsonMapper jsonMapper;

    /** Saves the current description as a version if it changed since the newest one. Called by the live text. */
    public void save(UUID workspaceId, UUID issueId, UUID userId, DescriptionVersionSource source) {
        lockedExecutor.run(Issue.class, issueId, () -> issueVersionStore.saveIfChanged(workspaceId, issueId, userId,
                source));
    }

    /** The history, newest first. {@code before} (exclusive) and {@code limit} page through it. */
    @Transactional(readOnly = true)
    public DescriptionVersionPageResponse list(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId,
                                               Instant before, Integer limit) {
        requireIssue(userId, workspaceId, sectionId, issueId);

        int size = limit == null
                ? DEFAULT_PAGE_SIZE
                : Math.max(1, Math.min(limit, MAX_PAGE_SIZE));
        LocalDateTime cutoff = before == null
                ? null
                : LocalDateTime.ofInstant(before, ZoneOffset.UTC);

        List<IssueDescriptionVersion> rows = issueDescriptionVersionRepository.findPage(issueId, workspaceId, cutoff,
                PageRequest.of(0, size + 1));

        boolean hasMore = rows.size() > size;
        List<IssueDescriptionVersion> page = hasMore
                ? rows.subList(0, size)
                : rows;

        Map<UUID, VersionAuthorResponse> authors = authorsOf(page);

        List<DescriptionVersionResponse> versions = page.stream()
                .map(version -> new DescriptionVersionResponse(version.getId(), DateUtils.toInstant(version.getCreatedAt()),
                        authors.get(version.getCreatedBy()), version.getSource()))
                .toList();

        Instant next = hasMore
                ? DateUtils.toInstant(page.get(page.size() - 1).getCreatedAt())
                : null;

        return new DescriptionVersionPageResponse(versions, next);
    }

    /** One version with its text. */
    @Transactional(readOnly = true)
    public DescriptionVersionDetailResponse get(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId,
                                                UUID versionId) {
        requireIssue(userId, workspaceId, sectionId, issueId);

        IssueDescriptionVersion version = requireVersion(workspaceId, issueId, versionId);

        return new DescriptionVersionDetailResponse(version.getId(), DateUtils.toInstant(version.getCreatedAt()),
                authorsOf(List.of(version)).get(version.getCreatedBy()), version.getSource(),
                jsonMapper.readTree(version.getContent()));
    }

    /**
     * Makes an old version the description again. The text as it is now is saved as a version first, so the restore
     * can be undone; the live text starts again from the restored one and everyone who has it open is told.
     */
    public void restore(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, UUID versionId) {
        sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.ISSUE_EDIT);

        lockedExecutor.run(Issue.class, issueId, () -> {
            IssueDescriptionVersion version = requireVersion(workspaceId, issueId, versionId);

            issueVersionStore.saveIfChanged(workspaceId, issueId, userId, DescriptionVersionSource.BEFORE_RESTORE);

            ObjectNode change = jsonMapper.createObjectNode();
            change.set("description", jsonMapper.readTree(version.getContent()));

            // Checks the permission and the text again, writes the description and announces the change.
            issueUpdateService.update(userId, workspaceId, sectionId, issueId, change);

            issueVersionStore.afterRestore(workspaceId, sectionId, issueId, userId, versionId);

            liveDocNotifier.reset(issueId);
        });
    }

    private void requireIssue(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId) {
        sectionAccess.requireVisible(userId, workspaceId, sectionId);

        if (issueRepository.findByIdAndSectionIdAndWorkspaceId(issueId, sectionId, workspaceId).isEmpty()) {
            throw new ResourceNotFoundException(IssueService.NOT_FOUND);
        }
    }

    private IssueDescriptionVersion requireVersion(UUID workspaceId, UUID issueId, UUID versionId) {
        return issueDescriptionVersionRepository.findByIdAndIssueIdAndWorkspaceId(versionId, issueId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));
    }

    private Map<UUID, VersionAuthorResponse> authorsOf(List<IssueDescriptionVersion> versions) {
        Set<UUID> ids = versions.stream()
                .map(IssueDescriptionVersion::getCreatedBy)
                .filter(id -> id != null)
                .collect(Collectors.toSet());

        Map<UUID, VersionAuthorResponse> authors = new HashMap<>();

        for (User user : userRepository.findAllById(ids)) {
            authors.put(user.getId(), new VersionAuthorResponse(user.getId(), user.getDisplayName()));
        }

        return authors;
    }
}
