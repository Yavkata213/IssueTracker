package me.yavor.issuetracker.data.dtos.workspace;

import me.yavor.issuetracker.data.entities.workspace.Workspace;

import java.util.UUID;

/** A workspace as the frontend knows it (type Workspace). */
public record WorkspaceResponse(UUID id, String name, String slug, UUID ownerId, String logoUrl, UUID defaultRoleId) {
    public static WorkspaceResponse of(Workspace workspace) {
        return new WorkspaceResponse(workspace.getId(), workspace.getName(), workspace.getSlug(),
                workspace.getOwnerId(), workspace.getLogoUrl(), workspace.getDefaultRoleId());
    }
}
