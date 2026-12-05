package me.yavor.issuetracker.data.services.workspace;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.MemberCountsResponse;
import me.yavor.issuetracker.data.dtos.workspace.MemberSectionRoleResponse;
import me.yavor.issuetracker.data.dtos.workspace.WorkspaceMemberPageResponse;
import me.yavor.issuetracker.data.dtos.workspace.WorkspaceMemberResponse;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.enums.MemberSort;
import me.yavor.issuetracker.data.enums.MemberStatus;
import me.yavor.issuetracker.data.enums.MemberStatusFilter;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.data.repositories.section.MemberSectionRoleRow;
import me.yavor.issuetracker.data.repositories.section.SectionMemberRepository;
import me.yavor.issuetracker.data.repositories.section.SectionRepository;
import me.yavor.issuetracker.data.repositories.workspace.MemberRow;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.repositories.workspace.StatusCount;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceMemberRepository;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** The members table of the workspace settings. Filtering, sorting and paging happen here, not in the browser. */
@Service
@RequiredArgsConstructor
public class WorkspaceMemberService {
    static final int MAX_PAGE_SIZE = 100;

    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final RoleRepository roleRepository;
    private final SectionRepository sectionRepository;
    private final SectionMemberRepository sectionMemberRepository;
    private final WorkspaceAccess workspaceAccess;

    /**
     * One page of the members. Needs {@code workspace.members.view}. People who were invited and have not joined
     * come with invitations; until then there are none.
     *
     * @param roleId    only members with this workspace role, or null for every role
     * @param sectionId only members of this section, or null for every member
     * @param page      starts at 0
     */
    @Transactional(readOnly = true)
    public WorkspaceMemberPageResponse page(UUID userId, UUID workspaceId, String search, UUID roleId, UUID sectionId,
                                            MemberStatusFilter status, String sort, int page, int size) {
        workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_MEMBERS_VIEW);

        if (page < 0) {
            throw new InvalidInputException("Invalid page.", "page");
        }

        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidInputException("The page size must be between 1 and %d.".formatted(MAX_PAGE_SIZE), "size");
        }

        MemberSort order = MemberSort.ofValue(sort)
                .orElseThrow(() -> new InvalidInputException("Unknown sort order.", "sort"));

        String pattern = SearchText.likePattern(search);

        List<UUID> roleIds = rolesToShow(workspaceId, roleId);

        requireSectionOfWorkspace(workspaceId, sectionId);

        MemberCountsResponse counts = counts(workspaceId);

        List<MemberStatus> statuses = statusesOf(status);

        if (statuses.isEmpty()) {
            return new WorkspaceMemberPageResponse(List.of(), 0, counts);
        }

        Page<MemberRow> rows = workspaceMemberRepository.findPage(workspaceId, statuses, roleIds, pattern,
                sectionId != null, sectionId, PageRequest.of(page, size, sortOf(order)));

        Map<UUID, List<MemberSectionRoleResponse>> sectionRoles = sectionRolesOf(workspaceId, rows.getContent());

        List<WorkspaceMemberResponse> items = rows.getContent().stream()
                .map(row -> WorkspaceMemberResponse.of(row, sectionRoles.getOrDefault(row.getUserId(), List.of())))
                .toList();

        return new WorkspaceMemberPageResponse(items, rows.getTotalElements(), counts);
    }

    /** Refuses a section that is not one of this workspace; null means no filter. */
    private void requireSectionOfWorkspace(UUID workspaceId, UUID sectionId) {
        if (sectionId != null && sectionRepository.findByIdAndWorkspaceId(sectionId, workspaceId).isEmpty()) {
            throw new InvalidInputException("Unknown section.", "sectionId");
        }
    }

    /** The section roles of the people on the page, as chips, by section name. */
    private Map<UUID, List<MemberSectionRoleResponse>> sectionRolesOf(UUID workspaceId, List<MemberRow> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }

        List<UUID> userIds = rows.stream().map(MemberRow::getUserId).toList();

        return sectionMemberRepository.findRolesOfUsers(workspaceId, userIds).stream()
                .collect(Collectors.groupingBy(MemberSectionRoleRow::getUserId,
                        Collectors.mapping(row -> new MemberSectionRoleResponse(row.getSectionId(),
                                row.getSectionName(), row.getRoleName()), Collectors.toList())));
    }

    /** The given role (which must be a workspace role of this workspace), or all workspace roles. */
    private List<UUID> rolesToShow(UUID workspaceId, UUID roleId) {
        List<UUID> roleIds = roleRepository.findByWorkspaceIdAndScopeOrderById(workspaceId, RoleScope.WORKSPACE).stream()
                .map(Role::getId).toList();

        if (roleId == null) {
            return roleIds;
        }

        if (!roleIds.contains(roleId)) {
            throw new InvalidInputException("Unknown role.", "roleId");
        }

        return List.of(roleId);
    }

    /** The member statuses a filter shows. INVITED is no member status: those rows come with invitations. */
    private static List<MemberStatus> statusesOf(MemberStatusFilter filter) {
        return switch (filter) {
            case ALL -> List.of(MemberStatus.ACTIVE, MemberStatus.DEACTIVATED);
            case ACTIVE -> List.of(MemberStatus.ACTIVE);
            case DEACTIVATED -> List.of(MemberStatus.DEACTIVATED);
            case INVITED -> List.of();
        };
    }

    /** The first sort key is the one asked for; the person's id keeps the order stable between pages. */
    private static Sort sortOf(MemberSort order) {
        Sort.Order first = switch (order) {
            case NAME -> Sort.Order.asc("displayName").ignoreCase();
            case LAST_ACTIVE -> Sort.Order.desc("lastActiveAt").nullsLast();
            case JOINED -> Sort.Order.desc("joinedAt");
        };

        return Sort.by(first, Sort.Order.asc("userId"));
    }

    private MemberCountsResponse counts(UUID workspaceId) {
        Map<MemberStatus, Long> byStatus = workspaceMemberRepository.countByStatus(workspaceId).stream()
                .collect(Collectors.toMap(StatusCount::getStatus, StatusCount::getMembers, Long::sum));

        long active = byStatus.getOrDefault(MemberStatus.ACTIVE, 0L);

        long deactivated = byStatus.getOrDefault(MemberStatus.DEACTIVATED, 0L);

        return new MemberCountsResponse(active + deactivated, active, 0, deactivated);
    }
}
