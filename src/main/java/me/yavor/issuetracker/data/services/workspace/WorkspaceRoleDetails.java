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

/** Builds the role details (member count and permission keys) the settings pages show. */
@Component
@RequiredArgsConstructor
class WorkspaceRoleDetails {
    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;

    /** Every workspace role of the workspace, oldest first. */
    List<RoleDetailResponse> listFor(UUID workspaceId) {
        return of(workspaceId, roleRepository.findByWorkspaceIdAndScopeOrderById(workspaceId, RoleScope.WORKSPACE));
    }

    RoleDetailResponse of(Role role) {
        return of(role.getWorkspaceId(), List.of(role)).getFirst();
    }

    private List<RoleDetailResponse> of(UUID workspaceId, Collection<Role> roles) {
        if (roles.isEmpty()) {
            return List.of();
        }

        Map<UUID, Long> memberCounts = workspaceMemberRepository.countByRole(workspaceId).stream()
                .collect(Collectors.toMap(RoleMemberCount::getRoleId, RoleMemberCount::getMembers));

        Map<UUID, List<String>> permissionKeys = rolePermissionRepository
                .findKeysByRoleIds(roles.stream().map(Role::getId).toList()).stream()
                .collect(Collectors.groupingBy(RolePermissionKey::getRoleId,
                        Collectors.mapping(RolePermissionKey::getPermissionKey, Collectors.toList())));

        return roles.stream()
                .map(role -> RoleDetailResponse.of(role, memberCounts.getOrDefault(role.getId(), 0L),
                        permissionKeys.getOrDefault(role.getId(), List.of()).stream().sorted().toList()))
                .toList();
    }
}
