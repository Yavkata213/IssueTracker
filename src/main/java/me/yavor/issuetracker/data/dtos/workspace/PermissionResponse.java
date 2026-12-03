package me.yavor.issuetracker.data.dtos.workspace;

import me.yavor.issuetracker.data.entities.workspace.Permission;
import me.yavor.issuetracker.data.enums.RoleScope;

import java.util.UUID;

/** An entry of the permission catalog (type Permission). */
public record PermissionResponse(UUID id, String key, String name, RoleScope scope, String category,
                                 String description) {
    public static PermissionResponse of(Permission permission) {
        return new PermissionResponse(permission.getId(), permission.getPermissionKey(), permission.getName(),
                permission.getScope(), permission.getCategory(), permission.getDescription());
    }
}
