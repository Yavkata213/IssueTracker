package me.yavor.issuetracker.data.dtos.workspace;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST /api/workspaces. The rules for the values are checked by the service. */
public record CreateWorkspaceRequest(
        @NotNull(message = "Workspace name is required.") @Size(max = 200, message = "The workspace name is too long.") String name,
        @NotNull(message = "Enter a URL for the workspace.") @Size(max = 200, message = "The URL is too long.") String slug) {
}
