package me.yavor.issuetracker.data.repositories.workspace;

import java.util.UUID;

/** A permission key a role grants: the result row of {@link RolePermissionRepository#findKeysByRoleIds}. */
public interface RolePermissionKey {
    UUID getRoleId();

    String getPermissionKey();
}
