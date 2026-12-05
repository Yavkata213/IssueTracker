package me.yavor.issuetracker.data.dtos.workspace;

import me.yavor.issuetracker.data.dtos.section.SectionResponse;

import java.util.List;

/**
 * Everything the General and Roles tabs show (type WorkspaceSettingsData). {@code sections} lists the sections
 * for the members filter.
 */
public record WorkspaceSettingsResponse(WorkspaceResponse workspace, List<String> permissions,
                                        List<RoleDetailResponse> roles, List<PermissionResponse> permissionCatalog,
                                        List<SectionResponse> sections) {
}
