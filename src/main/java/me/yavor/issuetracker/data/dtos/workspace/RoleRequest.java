package me.yavor.issuetracker.data.dtos.workspace;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** A role to create or to replace (POST and PUT .../roles). The rules for the values are checked by the service. */
public record RoleRequest(
        @NotNull(message = "Role name is required.") @Size(max = 200, message = "The role name is too long.") String name,
        @Size(max = 2000, message = "The description is too long.") String description,
        @NotNull(message = "Permissions are required.") @Size(max = 100, message = "Too many permissions.") List<@NotNull String> permissionKeys) {
}
