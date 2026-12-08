package me.yavor.issuetracker.data.dtos.workspace;

import me.yavor.issuetracker.data.entities.workspace.Workspace;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** A workspace as the frontend knows it (type Workspace). */
public record WorkspaceResponse(UUID id, String name, String slug, UUID ownerId, String logoUrl, UUID defaultRoleId) {
    public static WorkspaceResponse of(Workspace workspace) {
        return new WorkspaceResponse(workspace.getId(), workspace.getName(), workspace.getSlug(),
                workspace.getOwnerId(), logoUrlOf(workspace), workspace.getDefaultRoleId());
    }

    /**
     * The API path of the logo, or null without one. It needs the access token like every other request, so the
     * frontend fetches it; the version (the time the logo was set) makes a new logo a new address for the browser cache.
     */
    public static String logoUrlOf(Workspace workspace) {
        LocalDateTime updatedAt = workspace.getLogoUpdatedAt();

        if (updatedAt == null) {
            return null;
        }

        return "/api/workspaces/%s/logo?v=%d".formatted(workspace.getId(),
                updatedAt.toInstant(ZoneOffset.UTC).toEpochMilli());
    }
}
