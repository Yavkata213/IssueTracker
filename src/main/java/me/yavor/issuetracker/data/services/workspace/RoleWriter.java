package me.yavor.issuetracker.data.services.workspace;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.workspace.Permission;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.entities.workspace.RolePermission;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.data.repositories.workspace.PermissionRepository;
import me.yavor.issuetracker.data.repositories.workspace.RolePermissionRepository;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.repositories.workspace.RolePermissionKey;
import me.yavor.issuetracker.utils.exceptions.impl.technical.TechnicalResourceNotFoundException;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/** Creates roles and writes the permissions they grant, for workspace roles and section roles alike. Runs inside the caller's transaction. */
@Component
@RequiredArgsConstructor
public class RoleWriter {
    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionRepository permissionRepository;

    /**
     * Creates a role with exactly these permissions.
     *
     * @param sectionId the section a SECTION role belongs to; null for a WORKSPACE role
     * @param system    built in: cannot be deleted
     */
    public Role create(UUID workspaceId, UUID sectionId, RoleScope scope, String name, String description,
                       boolean system, Collection<PermissionKey> permissions) {
        Role role = new Role();
        role.setWorkspaceId(workspaceId);
        role.setSectionId(sectionId);
        role.setScope(scope);
        role.setName(name);
        role.setDescription(description);
        role.setSystem(system);

        roleRepository.saveAndFlush(role);

        Map<String, UUID> catalog = catalogIds(scope);

        rolePermissionRepository.saveAll(permissions.stream()
                .map(permission -> new RolePermission(role.getId(), idOf(catalog, permission.key())))
                .toList());

        return role;
    }

    /**
     * Makes the role grant exactly the given permissions.
     *
     * @return what was added and removed (keys, sorted), ready for the audit log; empty when nothing changed
     */
    public Map<String, Object> replacePermissions(UUID roleId, RoleScope scope, Set<PermissionKey> granted) {
        Map<String, UUID> catalog = catalogIds(scope);

        Set<String> wanted = granted.stream().map(PermissionKey::key).collect(Collectors.toCollection(TreeSet::new));

        Set<String> current = rolePermissionRepository.findKeysByRoleIds(List.of(roleId)).stream()
                .map(RolePermissionKey::getPermissionKey).collect(Collectors.toCollection(TreeSet::new));

        Set<String> added = new TreeSet<>(wanted);
        added.removeAll(current);

        Set<String> removed = new TreeSet<>(current);
        removed.removeAll(wanted);

        if (!removed.isEmpty()) {
            rolePermissionRepository.deleteByRoleIdAndPermissionIds(roleId, idsOf(catalog, removed));
        }

        rolePermissionRepository.saveAll(idsOf(catalog, added).stream()
                .map(permissionId -> new RolePermission(roleId, permissionId))
                .toList());

        Map<String, Object> changes = new LinkedHashMap<>();

        if (!added.isEmpty()) {
            changes.put("permissionsAdded", added);
        }

        if (!removed.isEmpty()) {
            changes.put("permissionsRemoved", removed);
        }

        return changes;
    }

    private Map<String, UUID> catalogIds(RoleScope scope) {
        return permissionRepository.findByScopeOrderBySortOrder(scope).stream()
                .collect(Collectors.toMap(Permission::getPermissionKey, Permission::getId));
    }

    private static List<UUID> idsOf(Map<String, UUID> catalog, Collection<String> keys) {
        return keys.stream()
                .map(key -> idOf(catalog, key))
                .toList();
    }

    private static UUID idOf(Map<String, UUID> catalog, String key) {
        UUID id = catalog.get(key);

        if (id == null) {
            throw new TechnicalResourceNotFoundException("The permission catalog has no entry for %s".formatted(key));
        }

        return id;
    }
}
