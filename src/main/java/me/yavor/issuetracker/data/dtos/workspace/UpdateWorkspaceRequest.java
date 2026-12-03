package me.yavor.issuetracker.data.dtos.workspace;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * PATCH /api/workspaces/{workspaceId}: the General tab. The rules for the values are checked by the
 * service. {@code removeLogo} drops the current logo; uploading one is not available yet.
 */
public record UpdateWorkspaceRequest(
        @NotNull(message = "Workspace name is required.") @Size(max = 200, message = "The workspace name is too long.") String name,
        @NotNull(message = "Enter a URL for the workspace.") @Size(max = 200, message = "The URL is too long.") String slug,
        @NotNull(message = "Choose one of the workspace roles.") UUID defaultRoleId,
        boolean removeLogo) {
}
