package me.yavor.issuetracker.data.dtos.section;

import me.yavor.issuetracker.data.dtos.workspace.PermissionResponse;
import me.yavor.issuetracker.data.dtos.workspace.RoleDetailResponse;

import java.util.List;

/** Everything the section settings page shows (type SectionSettingsData). */
public record SectionSettingsResponse(SectionResponse section, List<String> permissions,
                                      List<RoleDetailResponse> roles, List<PermissionResponse> permissionCatalog,
                                      List<CategoryResponse> categories) {
}
