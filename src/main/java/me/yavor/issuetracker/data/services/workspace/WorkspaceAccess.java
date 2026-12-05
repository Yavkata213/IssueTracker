package me.yavor.issuetracker.data.services.workspace;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.workspace.WorkspaceMember;
import me.yavor.issuetracker.data.entities.workspace.WorkspaceMemberId;
import me.yavor.issuetracker.data.enums.MemberStatus;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.repositories.workspace.RolePermissionKey;
import me.yavor.issuetracker.data.repositories.workspace.RolePermissionRepository;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceMemberRepository;
import me.yavor.issuetracker.utils.exceptions.impl.business.ForbiddenException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The one place that decides whether a user may do something in a workspace. A workspace the user
 * is not an active member of is reported as not found (it must not be told apart from one that does
 * not exist); a member whose workspace role lacks the permission gets a refusal.
 */
@Service
@RequiredArgsConstructor
public class WorkspaceAccess {
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final RolePermissionRepository rolePermissionRepository;

    /**
     * Throws unless the user holds the workspace permission. Call it before any read or write.
     *
     * @return every workspace permission key the user holds, for callers that show them
     */
    @Transactional(readOnly = true)
    public Set<String> require(UUID userId, UUID workspaceId, PermissionKey permission) {
        Set<String> held = permissionsOf(userId, workspaceId);

        if (!held.contains(permission.key())) {
            throw new ForbiddenException("You do not have permission to do this.");
        }

        return held;
    }

    /**
     * Every workspace permission key the user holds.
     *
     * @throws ResourceNotFoundException when the user is not an active member of the workspace
     */
    @Transactional(readOnly = true)
    public Set<String> permissionsOf(UUID userId, UUID workspaceId) {
        WorkspaceMember membership = workspaceMemberRepository.findById(new WorkspaceMemberId(workspaceId, userId))
                .filter(member -> member.getStatus() == MemberStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found."));

        return rolePermissionRepository.findKeysByRoleIds(Set.of(membership.getRoleId())).stream()
                .map(RolePermissionKey::getPermissionKey)
                .collect(Collectors.toSet());
    }
}
