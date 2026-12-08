package me.yavor.issuetracker.data.services.issue;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.IssueDetailResponse;
import me.yavor.issuetracker.data.dtos.issue.IssueListItemResponse;
import me.yavor.issuetracker.data.entities.issue.Issue;
import me.yavor.issuetracker.data.entities.section.Section;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.LiveAction;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.SectionAuditAction;
import me.yavor.issuetracker.data.repositories.issue.IssueRepository;
import me.yavor.issuetracker.data.repositories.section.StatusRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.data.services.live.ChangeNotifier;
import me.yavor.issuetracker.data.services.section.SectionAccess;
import me.yavor.issuetracker.data.services.section.SectionPermissions;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reading one issue, creating issues, moving them on the board and marking them done. */
@Service
@RequiredArgsConstructor
public class IssueService {
    /** Gap between neighbours on the board, so a card can be dropped between two others. */
    private static final BigDecimal POSITION_STEP = BigDecimal.valueOf(1000);
    private static final double MAX_POSITION = 1e12;
    private static final Pattern ISSUE_KEY = Pattern.compile("^([A-Za-z]{2,5})-(\\d{1,9})$");
    static final String UNKNOWN_STATUS = "Unknown status.";
    public static final String NOT_FOUND = "Issue not found.";

    private final IssueRepository issueRepository;
    private final StatusRepository statusRepository;
    private final SectionAccess sectionAccess;
    private final IssueDetails issueDetails;
    private final IssueMapper issueMapper;
    private final LockedExecutor lockedExecutor;
    private final AuditLogService auditLogService;
    private final ChangeNotifier changeNotifier;

    /** The issue with a key such as {@code IT-142}; an old section key works too. Needs access to the section. */
    @Transactional(readOnly = true)
    public IssueDetailResponse detail(UUID userId, UUID workspaceId, String issueKey) {
        Matcher match = ISSUE_KEY.matcher(issueKey.strip());

        if (!match.matches()) {
            throw new ResourceNotFoundException(NOT_FOUND);
        }

        SectionPermissions access = sectionAccess.requireVisibleByKey(userId, workspaceId, match.group(1));

        Issue issue = issueRepository.findBySectionIdAndWorkspaceIdAndNumber(access.section().getId(), workspaceId,
                        Integer.parseInt(match.group(2)))
                .orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));

        return issueDetails.of(access, issue);
    }

    /**
     * Creates an issue in the status, at the end of its column. The number comes from the section's counter,
     * so creating issues of one section goes one after another. Needs {@code issue.create}.
     */
    public IssueListItemResponse create(UUID userId, UUID workspaceId, UUID sectionId, UUID statusId, String title) {
        String cleanTitle = IssueInput.requireTitle(title);

        return lockedExecutor.executeInTransaction(Section.class, sectionId, () -> {
            sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.ISSUE_CREATE);

            requireStatus(workspaceId, sectionId, statusId);

            Issue issue = new Issue();
            issue.setWorkspaceId(workspaceId);
            issue.setSectionId(sectionId);
            issue.setNumber(issueRepository.nextNumber(sectionId));
            issue.setTitle(cleanTitle);
            issue.setStatusId(statusId);
            issue.setBoardPosition(issueRepository.lastPositionIn(statusId).add(POSITION_STEP));
            issue.setCreatedBy(userId);

            issueRepository.saveAndFlush(issue);

            auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.ISSUE_CREATED,
                    AuditTargetType.ISSUE, issue.getId());

            return issueMapper.toListItem(issue, List.of(), List.of());
        });
    }

    /** Puts the issue in a column at a place. The caller computes the place between the new neighbours. Needs {@code issue.move}. */
    public void move(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, UUID statusId, double position) {
        if (!Double.isFinite(position) || Math.abs(position) > MAX_POSITION) {
            throw new InvalidInputException("Invalid position.", "boardPosition");
        }

        lockedExecutor.runInTransaction(Issue.class, issueId, () -> {
            sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.ISSUE_MOVE);

            Issue issue = requireIssue(workspaceId, sectionId, issueId);

            requireStatus(workspaceId, sectionId, statusId);

            issue.setStatusId(statusId);
            issue.setBoardPosition(BigDecimal.valueOf(position));

            issueRepository.saveAndFlush(issue);

            changeNotifier.changed(workspaceId, sectionId, LiveAction.ISSUE_MOVED, AuditTargetType.ISSUE, issueId,
                    userId);
        });
    }

    /** "Mark as complete" and "Reopen": only the done flag changes, never the status. Needs {@code issue.move}. */
    public IssueDetailResponse setCompleted(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId,
                                            boolean completed) {
        return lockedExecutor.executeInTransaction(Issue.class, issueId, () -> {
            SectionPermissions access = sectionAccess.require(userId, workspaceId, sectionId,
                    PermissionKey.ISSUE_MOVE);

            Issue issue = requireIssue(workspaceId, sectionId, issueId);

            issue.setCompletedAt(completed
                    ? DateUtils.now()
                    : null);
            issue.setCompletedBy(completed
                    ? userId
                    : null);

            issueRepository.saveAndFlush(issue);

            LiveAction action = completed
                    ? LiveAction.ISSUE_COMPLETED
                    : LiveAction.ISSUE_REOPENED;

            changeNotifier.changed(workspaceId, sectionId, action, AuditTargetType.ISSUE, issueId, userId);

            return issueDetails.of(access, issue);
        });
    }

    private Issue requireIssue(UUID workspaceId, UUID sectionId, UUID issueId) {
        return issueRepository.findByIdAndSectionIdAndWorkspaceId(issueId, sectionId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));
    }

    private void requireStatus(UUID workspaceId, UUID sectionId, UUID statusId) {
        if (statusRepository.findByIdAndSectionIdAndWorkspaceId(statusId, sectionId, workspaceId).isEmpty()) {
            throw new InvalidInputException(UNKNOWN_STATUS, "statusId");
        }
    }
}
