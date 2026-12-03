package me.yavor.issuetracker.data.dtos.workspace;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** PUT /api/workspaces/{workspaceId}/members/{userId}/role. */
public record AssignRoleRequest(@NotNull(message = "Choose a role.") UUID roleId) {
}
