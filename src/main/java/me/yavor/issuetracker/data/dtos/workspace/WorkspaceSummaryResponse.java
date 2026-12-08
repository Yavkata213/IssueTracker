package me.yavor.issuetracker.data.dtos.workspace;

import me.yavor.issuetracker.data.entities.workspace.Workspace;

import java.util.List;
import java.util.UUID;

/**
 * A workspace of the signed-in user with their place in it (type WorkspaceSummary): the fields of
 * {@link WorkspaceResponse} plus the member count, the name of their workspace role and the
 * workspace permission keys it grants.
 */
public record WorkspaceSummaryResponse(UUID id, String name, String slug, UUID ownerId, String logoUrl,
                                       UUID defaultRoleId, long memberCount, String roleName,
                                       List<String> permissions) {
    public static WorkspaceSummaryResponse of(Workspace workspace, long memberCount, String roleName,
                                              List<String> permissions) {
        return new WorkspaceSummaryResponse(workspace.getId(), workspace.getName(), workspace.getSlug(),
                workspace.getOwnerId(), WorkspaceResponse.logoUrlOf(workspace), workspace.getDefaultRoleId(), memberCount,
                roleName, permissions);
    }
}
