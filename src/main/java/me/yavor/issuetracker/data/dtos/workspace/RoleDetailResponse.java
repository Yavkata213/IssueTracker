package me.yavor.issuetracker.data.dtos.workspace;

import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.enums.RoleScope;

import java.util.List;
import java.util.UUID;

/** A role with its number of members and the permission keys it grants (type RoleDetail). */
public record RoleDetailResponse(UUID id, UUID workspaceId, RoleScope scope, UUID sectionId, String name,
                                 String description, boolean isSystem, long memberCount,
                                 List<String> permissionKeys) {
    public static RoleDetailResponse of(Role role, long memberCount, List<String> permissionKeys) {
        return new RoleDetailResponse(role.getId(), role.getWorkspaceId(), role.getScope(), role.getSectionId(),
                role.getName(), role.getDescription(), role.isSystem(), memberCount, permissionKeys);
    }
}
