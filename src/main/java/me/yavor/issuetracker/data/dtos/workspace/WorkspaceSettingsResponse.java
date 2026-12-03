package me.yavor.issuetracker.data.dtos.workspace;

import java.util.List;

/**
 * Everything the General and Roles tabs show (type WorkspaceSettingsData). {@code sections} lists the sections
 * for the members filter; sections are not built yet, so it is empty.
 */
public record WorkspaceSettingsResponse(WorkspaceResponse workspace, List<String> permissions,
                                        List<RoleDetailResponse> roles, List<PermissionResponse> permissionCatalog,
                                        List<Object> sections) {
}
