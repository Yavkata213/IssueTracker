package me.yavor.issuetracker.data.dtos.workspace;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * PATCH /api/workspaces/{workspaceId}: the General tab, as JSON or as the part "data" of a multipart request that
 * also carries the new logo. The rules for the values are checked by the service. {@code removeLogo} drops the
 * current logo (not together with a new one).
 */
public record UpdateWorkspaceRequest(
        @NotNull(message = "Workspace name is required.") @Size(max = 200, message = "The workspace name is too long.") String name,
        @NotNull(message = "Enter a URL for the workspace.") @Size(max = 200, message = "The URL is too long.") String slug,
        @NotNull(message = "Choose one of the workspace roles.") UUID defaultRoleId,
        boolean removeLogo) {
}
