package me.yavor.issuetracker.data.services.workspace;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.RoleDetailResponse;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.entities.workspace.Workspace;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.data.enums.WorkspaceAuditAction;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceMemberRepository;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.utils.exceptions.impl.business.ForbiddenException;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Creating, changing and deleting the workspace roles (the Roles tab). Needs {@code workspace.settings.roles}. */
@Service
@RequiredArgsConstructor
public class WorkspaceRoleService {
    private static final String OWNER_FIXED = "The Owner role cannot be changed.";

    private final RoleRepository roleRepository;
    private final RoleWriter roleWriter;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final WorkspaceAccess workspaceAccess;
    private final LockedExecutor lockedExecutor;
    private final RoleDetails roleDetails;
    private final AuditLogService auditLogService;

    public RoleDetailResponse create(UUID userId, UUID workspaceId, String name, String description,
                                     List<String> permissionKeys, String clientIp) {
        String cleanName = RoleInput.requireName(name);
        String cleanDescription = RoleInput.cleanDescription(description);
        Set<PermissionKey> granted = RoleInput.requirePermissions(permissionKeys, RoleScope.WORKSPACE);

        return lockedExecutor.executeInTransaction(Workspace.class, workspaceId, () -> {
            workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_SETTINGS_ROLES);

            requireNameFree(workspaceId, cleanName, null);

            Role role = roleWriter.create(workspaceId, null, RoleScope.WORKSPACE, cleanName, cleanDescription, false,
                    granted);

            auditLogService.workspaceEvent(workspaceId, userId, WorkspaceAuditAction.ROLE_CREATED,
                    AuditTargetType.ROLE, role.getId(), clientIp, Map.of("name", cleanName));

            return roleDetails.of(role);
        });
    }

    /** Replaces name, description and permissions. Everyone holding the role has the new permissions at once. */
    public RoleDetailResponse update(UUID userId, UUID workspaceId, UUID roleId, String name, String description,
                                     List<String> permissionKeys, String clientIp) {
        String cleanName = RoleInput.requireName(name);

        String cleanDescription = RoleInput.cleanDescription(description);

        Set<PermissionKey> granted = RoleInput.requirePermissions(permissionKeys, RoleScope.WORKSPACE);

        return lockedExecutor.executeInTransaction(Workspace.class, workspaceId, () -> {
            workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_SETTINGS_ROLES);

            Role role = requireEditableRole(workspaceId, roleId);

            requireNameFree(workspaceId, cleanName, roleId);

            Map<String, Object> changes = new LinkedHashMap<>();

            if (!role.getName().equals(cleanName)) {
                changes.put("name", Map.of("from", role.getName(), "to", cleanName));
            }

            if (!Objects.equals(role.getDescription(), cleanDescription)) {
                changes.put("descriptionChanged", true);
            }

            changes.putAll(roleWriter.replacePermissions(role.getId(), RoleScope.WORKSPACE, granted));

            role.setName(cleanName);
            role.setDescription(cleanDescription);

            roleRepository.saveAndFlush(role);

            if (!changes.isEmpty()) {
                auditLogService.workspaceEvent(workspaceId, userId, WorkspaceAuditAction.ROLE_UPDATED,
                        AuditTargetType.ROLE, roleId, clientIp, changes);
            }

            return roleDetails.of(role);
        });
    }

    /** Refused for the Owner role, the default role of the workspace and roles that still have members. */
    public void delete(UUID userId, UUID workspaceId, UUID roleId, String clientIp) {
        lockedExecutor.runInTransaction(Workspace.class, workspaceId, () -> {
            workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_SETTINGS_ROLES);

            Role role = requireEditableRole(workspaceId, roleId);

            Workspace workspace = workspaceRepository.findById(workspaceId)
                    .orElseThrow(() -> new ResourceNotFoundException("Workspace not found."));

            if (roleId.equals(workspace.getDefaultRoleId())) {
                throw new InvalidInputException(
                        "This is the default role for new members. Choose another default first.");
            }

            if (workspaceMemberRepository.existsByWorkspaceIdAndRoleId(workspaceId, roleId)) {
                throw new InvalidInputException("This role still has members. Move them to another role first.");
            }

            roleRepository.delete(role);
            roleRepository.flush();

            auditLogService.workspaceEvent(workspaceId, userId, WorkspaceAuditAction.ROLE_DELETED,
                    AuditTargetType.ROLE, roleId, clientIp, Map.of("name", role.getName()));
        });
    }

    /** A WORKSPACE role of the workspace that may be changed: the built-in Owner role may not. */
    private Role requireEditableRole(UUID workspaceId, UUID roleId) {
        Role role = roleRepository.findByIdAndWorkspaceIdAndScope(roleId, workspaceId, RoleScope.WORKSPACE)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found."));

        if (role.isSystem()) {
            throw new ForbiddenException(OWNER_FIXED);
        }

        return role;
    }

    private void requireNameFree(UUID workspaceId, String name, UUID ownRoleId) {
        boolean taken = roleRepository.findByWorkspaceIdAndScopeOrderById(workspaceId, RoleScope.WORKSPACE).stream()
                .anyMatch(other -> !other.getId().equals(ownRoleId) && other.getName().equalsIgnoreCase(name));

        if (taken) {
            throw new InvalidInputException("A role with this name already exists.", "name");
        }
    }
}
