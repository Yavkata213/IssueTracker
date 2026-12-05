package me.yavor.issuetracker.data.services.issue;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.BoardResponse;
import me.yavor.issuetracker.data.dtos.issue.IssueListItemResponse;
import me.yavor.issuetracker.data.dtos.section.SectionResponse;
import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;
import me.yavor.issuetracker.data.entities.issue.Issue;
import me.yavor.issuetracker.data.entities.issue.IssueAssignee;
import me.yavor.issuetracker.data.entities.issue.IssueCategory;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.repositories.issue.IssueAssigneeRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueCategoryRepository;
import me.yavor.issuetracker.data.repositories.issue.IssueRepository;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.services.section.SectionAccess;
import me.yavor.issuetracker.data.services.section.SectionCategoryService;
import me.yavor.issuetracker.data.services.section.SectionPermissions;
import me.yavor.issuetracker.data.services.section.SectionStatusService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** The board and table of a section: its statuses, categories and every issue. Needs access to the section. */
@Service
@RequiredArgsConstructor
public class BoardService {
    private final IssueRepository issueRepository;
    private final IssueCategoryRepository issueCategoryRepository;
    private final IssueAssigneeRepository issueAssigneeRepository;
    private final RoleRepository roleRepository;
    private final SectionStatusService sectionStatusService;
    private final SectionCategoryService sectionCategoryService;
    private final SectionAccess sectionAccess;
    private final IssueMapper issueMapper;

    /** The board of the section with this current or earlier key. */
    @Transactional(readOnly = true)
    public BoardResponse get(UUID userId, UUID workspaceId, String sectionKey) {
        SectionPermissions access = sectionAccess.requireVisibleByKey(userId, workspaceId, sectionKey);

        UUID sectionId = access.section().getId();

        List<Issue> issues = issueRepository.findBySectionIdAndWorkspaceIdOrderByBoardPositionAscIdAsc(sectionId,
                workspaceId);

        Map<UUID, List<UUID>> categoryIds = issueCategoryRepository.findBySectionId(sectionId).stream()
                .collect(Collectors.groupingBy(IssueCategory::getIssueId,
                        Collectors.mapping(IssueCategory::getCategoryId, Collectors.toList())));

        Map<UUID, List<UUID>> assigneeIds = issueAssigneeRepository.findBySectionId(sectionId).stream()
                .collect(Collectors.groupingBy(IssueAssignee::getIssueId,
                        Collectors.mapping(IssueAssignee::getUserId, Collectors.toList())));

        Set<UUID> memberIds = new HashSet<>(assigneeIds.values().stream().flatMap(List::stream).toList());
        memberIds.add(userId);

        List<UserSummaryResponse> members = List.copyOf(issueMapper.usersById(memberIds).values());

        List<IssueListItemResponse> items = issues.stream()
                .map(issue -> issueMapper.toListItem(issue, categoryIds.getOrDefault(issue.getId(), List.of()),
                        assigneeIds.getOrDefault(issue.getId(), List.of())))
                .toList();

        return new BoardResponse(SectionResponse.of(access.section()), roleNameOf(access),
                access.keys().stream().sorted().toList(), sectionStatusService.list(workspaceId, sectionId),
                sectionCategoryService.list(workspaceId, sectionId), members, items);
    }

    private String roleNameOf(SectionPermissions access) {
        return roleRepository.findById(access.roleId())
                .map(Role::getName)
                .orElse("");
    }
}
