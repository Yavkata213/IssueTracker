package me.yavor.issuetracker.data.services.issue;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.IssueDetailResponse;
import me.yavor.issuetracker.data.entities.issue.AssignmentEvent;
import me.yavor.issuetracker.data.entities.issue.Issue;
import me.yavor.issuetracker.data.entities.issue.IssueAssignee;
import me.yavor.issuetracker.data.entities.issue.IssueCategory;
import me.yavor.issuetracker.data.enums.AssignmentEventType;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.LiveAction;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.repositories.issue.AssignmentEventRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueAssigneeRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueCategoryRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueRepository;
import me.yavor.issuetracker.data.repositories.section.CategoryRepository;
import me.yavor.issuetracker.data.repositories.section.SectionMemberRepository;
import me.yavor.issuetracker.data.repositories.section.StatusRepository;
import me.yavor.issuetracker.data.services.attachment.AttachmentService;
import me.yavor.issuetracker.data.services.live.ChangeNotifier;
import me.yavor.issuetracker.data.services.section.SectionAccess;
import me.yavor.issuetracker.data.services.section.SectionPermissions;
import me.yavor.issuetracker.data.entities.section.Category;
import me.yavor.issuetracker.utils.exceptions.impl.business.ForbiddenException;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Changing an issue from the issue page: only the fields that are given are written. Content needs
 * {@code issue.edit}, the status {@code issue.move}, the assignees {@code issue.assign.others} (or
 * {@code issue.assign.self} when the person only adds or removes themself).
 */
@Service
@RequiredArgsConstructor
public class IssueUpdateService {
    private static final String NO_PERMISSION = "You do not have permission to do this.";

    private final IssueRepository issueRepository;
    private final IssueCategoryRepository issueCategoryRepository;
    private final IssueAssigneeRepository issueAssigneeRepository;
    private final AssignmentEventRepository assignmentEventRepository;
    private final StatusRepository statusRepository;
    private final CategoryRepository categoryRepository;
    private final SectionMemberRepository sectionMemberRepository;
    private final SectionAccess sectionAccess;
    private final AttachmentService attachmentService;
    private final ChangeNotifier changeNotifier;
    private final IssueDetails issueDetails;
    private final LockedExecutor lockedExecutor;
    private final JsonMapper jsonMapper;

    public IssueDetailResponse update(UUID userId, UUID workspaceId, UUID sectionId, UUID issueId, JsonNode body) {
        IssuePatch patch = IssuePatch.of(body);

        // Everything is checked for type and size before the lock is taken and before anything is written.
        String title = patch.hasTitle()
                ? patch.title()
                : null;
        JsonNode description = patch.hasDescription()
                ? patch.description()
                : null;
        Set<UUID> pictureIds = RichTextCheck.imageIds(description);
        Set<UUID> categoryIds = patch.hasCategories()
                ? patch.categoryIds()
                : null;
        Set<UUID> assigneeIds = patch.hasAssignees()
                ? patch.assigneeIds()
                : null;

        return lockedExecutor.executeInTransaction(Issue.class, issueId, () -> {
            SectionPermissions access = sectionAccess.requireVisible(userId, workspaceId, sectionId);

            requirePermissions(access.keys(), patch);

            Issue issue = issueRepository.findByIdAndSectionIdAndWorkspaceId(issueId, sectionId, workspaceId)
                    .orElseThrow(() -> new ResourceNotFoundException(IssueService.NOT_FOUND));

            if (patch.hasStatus()) {
                requireStatus(workspaceId, sectionId, patch.statusId());
            }

            if (categoryIds != null) {
                requireCategories(workspaceId, sectionId, categoryIds);
            }

            List<UUID> assigneeChanges = assigneeIds == null
                    ? List.of()
                    : changedAssignees(issueId, sectionId, assigneeIds);

            requireAssigneePermission(access.keys(), userId, assigneeChanges);

            if (patch.hasDescription()) {
                attachmentService.applyDescriptionPictures(workspaceId, issueId, pictureIds);
            }

            write(issue, patch, title, description);

            if (categoryIds != null) {
                replaceCategories(issue, categoryIds);
            }

            if (assigneeIds != null) {
                replaceAssignees(userId, issue, assigneeIds);
            }

            // The issue counts as changed even when only its categories or assignees were.
            issue.setUpdatedAt(DateUtils.now());

            issueRepository.saveAndFlush(issue);

            changeNotifier.changed(workspaceId, sectionId, LiveAction.ISSUE_UPDATED, AuditTargetType.ISSUE, issueId,
                    userId);

            return issueDetails.of(access, issue);
        });
    }

    private static void requirePermissions(Set<String> keys, IssuePatch patch) {
        if (patch.editsContent() && !keys.contains(PermissionKey.ISSUE_EDIT.key())) {
            throw new ForbiddenException(NO_PERMISSION);
        }

        if (patch.hasStatus() && !keys.contains(PermissionKey.ISSUE_MOVE.key())) {
            throw new ForbiddenException(NO_PERMISSION);
        }
    }

    private void requireStatus(UUID workspaceId, UUID sectionId, UUID statusId) {
        if (statusRepository.findByIdAndSectionIdAndWorkspaceId(statusId, sectionId, workspaceId).isEmpty()) {
            throw new InvalidInputException(IssueService.UNKNOWN_STATUS, "statusId");
        }
    }

    private void requireCategories(UUID workspaceId, UUID sectionId, Set<UUID> categoryIds) {
        Set<UUID> own = categoryRepository.findBySectionIdAndWorkspaceIdOrderByNameAscIdAsc(sectionId, workspaceId)
                .stream()
                .map(Category::getId)
                .collect(Collectors.toSet());

        if (!own.containsAll(categoryIds)) {
            throw new InvalidInputException("Unknown category.", "categoryIds");
        }
    }

    /** The people who would be added or removed. Someone new has to be a member of the section. */
    private List<UUID> changedAssignees(UUID issueId, UUID sectionId, Set<UUID> wanted) {
        Set<UUID> current = issueAssigneeRepository.findByIssueId(issueId).stream()
                .map(IssueAssignee::getUserId)
                .collect(Collectors.toSet());

        Set<UUID> members = new HashSet<>(sectionMemberRepository.findUserIdsBySectionId(sectionId));

        for (UUID id : wanted) {
            if (!current.contains(id) && !members.contains(id)) {
                throw new InvalidInputException("Only members of the section can be assigned.", "assigneeIds");
            }
        }

        Set<UUID> changed = new HashSet<>(wanted);
        changed.removeAll(current);

        Set<UUID> removed = new HashSet<>(current);
        removed.removeAll(wanted);
        changed.addAll(removed);

        return List.copyOf(changed);
    }

    private static void requireAssigneePermission(Set<String> keys, UUID userId, List<UUID> changed) {
        if (changed.isEmpty() || keys.contains(PermissionKey.ISSUE_ASSIGN_OTHERS.key())) {
            return;
        }

        boolean onlyThemself = changed.stream().allMatch(userId::equals);

        if (!onlyThemself || !keys.contains(PermissionKey.ISSUE_ASSIGN_SELF.key())) {
            throw new ForbiddenException(NO_PERMISSION);
        }
    }

    private void write(Issue issue, IssuePatch patch, String title, JsonNode description) {
        if (patch.hasTitle()) {
            issue.setTitle(title);
        }

        if (patch.hasDescription()) {
            issue.setDescription(description == null
                    ? null
                    : jsonMapper.writeValueAsString(description));
        }

        if (patch.hasPriority()) {
            issue.setPriority(patch.priority());
        }

        if (patch.hasEffort()) {
            issue.setEffortHours(patch.effortHours());
        }

        if (patch.hasDueDate()) {
            issue.setDueDate(patch.dueDate());
        }

        if (patch.hasStatus() && !patch.statusId().equals(issue.getStatusId())) {
            BigDecimal last = issueRepository.lastPositionIn(patch.statusId());

            issue.setStatusId(patch.statusId());
            issue.setBoardPosition(last.add(BigDecimal.valueOf(1000)));
        }
    }

    private void replaceCategories(Issue issue, Set<UUID> wanted) {
        List<IssueCategory> current = issueCategoryRepository.findByIssueId(issue.getId());

        Set<UUID> present = current.stream()
                .map(IssueCategory::getCategoryId)
                .collect(Collectors.toSet());

        issueCategoryRepository.deleteAll(current.stream()
                .filter(link -> !wanted.contains(link.getCategoryId()))
                .toList());

        for (UUID categoryId : wanted) {
            if (!present.contains(categoryId)) {
                IssueCategory link = new IssueCategory();
                link.setIssueId(issue.getId());
                link.setCategoryId(categoryId);
                link.setWorkspaceId(issue.getWorkspaceId());

                issueCategoryRepository.save(link);
            }
        }
    }

    private void replaceAssignees(UUID actorId, Issue issue, Set<UUID> wanted) {
        List<IssueAssignee> current = issueAssigneeRepository.findByIssueId(issue.getId());

        Set<UUID> present = current.stream()
                .map(IssueAssignee::getUserId)
                .collect(Collectors.toSet());

        for (IssueAssignee assignee : current) {
            if (!wanted.contains(assignee.getUserId())) {
                issueAssigneeRepository.delete(assignee);
                recordEvent(actorId, issue, assignee.getUserId(), AssignmentEventType.UNASSIGNED);
            }
        }

        for (UUID userId : wanted) {
            if (!present.contains(userId)) {
                IssueAssignee assignee = new IssueAssignee();
                assignee.setIssueId(issue.getId());
                assignee.setUserId(userId);
                assignee.setWorkspaceId(issue.getWorkspaceId());
                assignee.setAssignedBy(actorId);

                issueAssigneeRepository.save(assignee);
                recordEvent(actorId, issue, userId, AssignmentEventType.ASSIGNED);
            }
        }
    }

    private void recordEvent(UUID actorId, Issue issue, UUID userId, AssignmentEventType type) {
        AssignmentEvent event = new AssignmentEvent();
        event.setWorkspaceId(issue.getWorkspaceId());
        event.setIssueId(issue.getId());
        event.setUserId(userId);
        event.setActorId(actorId);
        event.setEvent(type);

        assignmentEventRepository.save(event);
    }
}
