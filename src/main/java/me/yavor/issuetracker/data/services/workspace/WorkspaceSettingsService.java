package me.yavor.issuetracker.data.services.workspace;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.section.SectionResponse;
import me.yavor.issuetracker.data.dtos.workspace.PermissionResponse;
import me.yavor.issuetracker.data.dtos.workspace.WorkspaceResponse;
import me.yavor.issuetracker.data.dtos.workspace.WorkspaceSettingsResponse;
import me.yavor.issuetracker.data.entities.section.Section;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.entities.workspace.Workspace;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.data.enums.WorkspaceAuditAction;
import me.yavor.issuetracker.data.repositories.section.SectionRepository;
import me.yavor.issuetracker.data.repositories.workspace.PermissionRepository;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The General tab of the workspace settings: reading everything the settings pages need, and changing the workspace. */
@Service
@RequiredArgsConstructor
public class WorkspaceSettingsService {
    private final WorkspaceRepository workspaceRepository;
    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final WorkspaceAccess workspaceAccess;
    private final LockedExecutor lockedExecutor;
    private final RoleDetails roleDetails;
    private final SectionRepository sectionRepository;
    private final AuditLogService auditLogService;

    /** Needs {@code workspace.settings.edit}. */
    @Transactional(readOnly = true)
    public WorkspaceSettingsResponse get(UUID userId, UUID workspaceId) {
        Set<String> permissions = workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_SETTINGS_EDIT);

        return new WorkspaceSettingsResponse(
                WorkspaceResponse.of(requireWorkspace(workspaceId)),
                permissions.stream().sorted().toList(),
                roleDetails.listFor(workspaceId),
                permissionRepository.findByScopeOrderBySortOrder(RoleScope.WORKSPACE).stream()
                        .map(PermissionResponse::of).toList(),
                sectionRepository.findByWorkspaceId(workspaceId).stream()
                        .sorted(Comparator.comparing(Section::getName, String.CASE_INSENSITIVE_ORDER))
                        .map(SectionResponse::of)
                        .toList());
    }

    /**
     * Changes name, URL, default role and (only to remove it) the logo. Needs {@code workspace.settings.edit}.
     * A URL taken by someone else at the same moment ends in the unique index (HTTP 409).
     */
    public WorkspaceResponse update(UUID userId, UUID workspaceId, String name, String slug, UUID defaultRoleId,
                                    boolean removeLogo, String clientIp) {
        String cleanName = WorkspaceInput.requireName(name);
        String cleanSlug = WorkspaceInput.requireSlug(slug);

        return lockedExecutor.executeInTransaction(Workspace.class, workspaceId, () ->
                updateLocked(userId, workspaceId, cleanName, cleanSlug, defaultRoleId, removeLogo, clientIp));
    }

    /** Runs under the workspace's lock and reads everything again. */
    private WorkspaceResponse updateLocked(UUID userId, UUID workspaceId, String name, String slug,
                                           UUID defaultRoleId, boolean removeLogo, String clientIp) {
        workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_SETTINGS_EDIT);

        Workspace workspace = requireWorkspace(workspaceId);

        Role defaultRole = requireDefaultRole(workspaceId, defaultRoleId);

        if (workspaceRepository.existsBySlugAndIdNot(slug, workspaceId)) {
            throw new InvalidInputException("This URL is already used by another workspace.", "slug");
        }

        Map<String, Object> changes = new LinkedHashMap<>();

        recordChange(changes, "name", workspace.getName(), name);
        recordChange(changes, "slug", workspace.getSlug(), slug);

        if (!defaultRoleId.equals(workspace.getDefaultRoleId())) {
            changes.put("defaultRole", Map.of("from", roleNameOf(workspaceId, workspace.getDefaultRoleId()),
                    "to", defaultRole.getName()));
        }

        if (removeLogo && workspace.getLogoUrl() != null) {
            changes.put("logoRemoved", true);
        }

        workspace.setName(name);
        workspace.setSlug(slug);
        workspace.setDefaultRoleId(defaultRoleId);

        if (removeLogo) {
            workspace.setLogoUrl(null);
        }

        workspaceRepository.saveAndFlush(workspace);

        if (!changes.isEmpty()) {
            auditLogService.workspaceEvent(workspaceId, userId, WorkspaceAuditAction.WORKSPACE_UPDATED,
                    AuditTargetType.WORKSPACE, workspaceId, clientIp, changes);
        }

        return WorkspaceResponse.of(workspace);
    }

    private Workspace requireWorkspace(UUID workspaceId) {
        return workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found."));
    }

    /** A workspace role of this workspace; the Owner role cannot be what everyone gets. */
    private Role requireDefaultRole(UUID workspaceId, UUID roleId) {
        Role role = roleRepository.findByIdAndWorkspaceIdAndScope(roleId, workspaceId, RoleScope.WORKSPACE)
                .orElseThrow(() -> new InvalidInputException("Choose one of the workspace roles.", "defaultRoleId"));

        if (role.isSystem()) {
            throw new InvalidInputException("The Owner role cannot be the default role.", "defaultRoleId");
        }

        return role;
    }

    private String roleNameOf(UUID workspaceId, UUID roleId) {
        return roleId == null
                ? ""
                : roleRepository.findByIdAndWorkspaceIdAndScope(roleId, workspaceId, RoleScope.WORKSPACE)
                        .map(Role::getName)
                        .orElse("");
    }

    private static void recordChange(Map<String, Object> changes, String field, String from, String to) {
        if (!from.equals(to)) {
            changes.put(field, Map.of("from", from, "to", to));
        }
    }
}
