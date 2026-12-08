package me.yavor.issuetracker.data.services.issue;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.IssueDetailResponse;
import me.yavor.issuetracker.data.dtos.section.CategoryResponse;
import me.yavor.issuetracker.data.dtos.section.SectionResponse;
import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;
import me.yavor.issuetracker.data.entities.issue.Issue;
import me.yavor.issuetracker.data.entities.issue.IssueAssignee;
import me.yavor.issuetracker.data.entities.issue.IssueCategory;
import me.yavor.issuetracker.data.repositories.issue.IssueAssigneeRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueCategoryRepository;
import me.yavor.issuetracker.data.repositories.section.SectionMemberRepository;
import me.yavor.issuetracker.data.services.attachment.AttachmentService;
import me.yavor.issuetracker.data.services.comment.IssueCommentService;
import me.yavor.issuetracker.data.services.section.SectionCategoryService;
import me.yavor.issuetracker.data.services.section.SectionPermissions;
import me.yavor.issuetracker.data.services.section.SectionStatusService;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Builds what the issue page and panel show. Call it where the access of the user is already checked. */
@Component
@RequiredArgsConstructor
class IssueDetails {
    private final IssueCategoryRepository issueCategoryRepository;
    private final IssueAssigneeRepository issueAssigneeRepository;
    private final SectionMemberRepository sectionMemberRepository;
    private final SectionStatusService sectionStatusService;
    private final SectionCategoryService sectionCategoryService;
    private final AttachmentService attachmentService;
    private final IssueCommentService issueCommentService;
    private final IssueMapper issueMapper;

    IssueDetailResponse of(SectionPermissions access, Issue issue) {
        UUID workspaceId = issue.getWorkspaceId();
        UUID sectionId = issue.getSectionId();

        List<UUID> categoryIds = issueCategoryRepository.findByIssueId(issue.getId()).stream()
                .map(IssueCategory::getCategoryId)
                .toList();

        List<UUID> assigneeIds = issueAssigneeRepository.findByIssueId(issue.getId()).stream()
                .map(IssueAssignee::getUserId)
                .toList();

        // An archived category stays visible on the issues that already have it.
        List<CategoryResponse> categories = sectionCategoryService.list(workspaceId, sectionId).stream()
                .filter(category -> !category.isArchived() || categoryIds.contains(category.id()))
                .toList();

        Set<UUID> assignableIds = new HashSet<>(sectionMemberRepository.findUserIdsBySectionId(sectionId));
        assignableIds.addAll(assigneeIds);

        Set<UUID> neededUsers = new HashSet<>(assignableIds);

        if (issue.getCreatedBy() != null) {
            neededUsers.add(issue.getCreatedBy());
        }

        Map<UUID, UserSummaryResponse> users = issueMapper.usersById(neededUsers);

        List<UserSummaryResponse> assignable = assignableIds.stream()
                .map(users::get)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(UserSummaryResponse::displayName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        return new IssueDetailResponse(issueMapper.toResponse(issue), SectionResponse.of(access.section()),
                access.keys().stream().sorted().toList(), sectionStatusService.list(workspaceId, sectionId),
                categories, categoryIds, assignable, assigneeIds, users.get(issue.getCreatedBy()),
                attachmentService.list(workspaceId, sectionId, issue.getId()),
                issueCommentService.list(workspaceId, issue.getId()), List.of());
    }
}
