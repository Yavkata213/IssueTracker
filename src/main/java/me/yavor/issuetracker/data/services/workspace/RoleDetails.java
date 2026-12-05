package me.yavor.issuetracker.data.services.workspace;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.RoleDetailResponse;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.data.repositories.workspace.RoleMemberCount;
import me.yavor.issuetracker.data.repositories.workspace.RolePermissionKey;
import me.yavor.issuetracker.data.repositories.workspace.RolePermissionRepository;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceMemberRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Builds the role details (member count and permission keys) the settings pages show, for workspace and section roles. */
@Component
@RequiredArgsConstructor
public class RoleDetails {
    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;

    /** Every workspace role of the workspace, oldest first. */
    List<RoleDetailResponse> listFor(UUID workspaceId) {
        List<Role> roles = roleRepository.findByWorkspaceIdAndScopeOrderById(workspaceId, RoleScope.WORKSPACE);

        return of(roles, workspaceMemberCounts(workspaceId));
    }

    /** A workspace role. */
    RoleDetailResponse of(Role role) {
        return of(List.of(role), workspaceMemberCounts(role.getWorkspaceId())).getFirst();
    }

    /**
     * The details of any roles; the caller knows how members are counted (in the workspace or in a section).
     *
     * @param memberCounts members per role id; a role that is missing has none
     */
    public List<RoleDetailResponse> of(Collection<Role> roles, Map<UUID, Long> memberCounts) {
        if (roles.isEmpty()) {
            return List.of();
        }

        Map<UUID, List<String>> permissionKeys = rolePermissionRepository
                .findKeysByRoleIds(roles.stream().map(Role::getId).toList()).stream()
                .collect(Collectors.groupingBy(RolePermissionKey::getRoleId,
                        Collectors.mapping(RolePermissionKey::getPermissionKey, Collectors.toList())));

        return roles.stream()
                .map(role -> RoleDetailResponse.of(role, memberCounts.getOrDefault(role.getId(), 0L),
                        permissionKeys.getOrDefault(role.getId(), List.of()).stream().sorted().toList()))
                .toList();
    }

    private Map<UUID, Long> workspaceMemberCounts(UUID workspaceId) {
        return workspaceMemberRepository.countByRole(workspaceId).stream()
                .collect(Collectors.toMap(RoleMemberCount::getRoleId, RoleMemberCount::getMembers));
    }
}
