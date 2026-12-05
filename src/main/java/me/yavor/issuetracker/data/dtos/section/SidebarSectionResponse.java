package me.yavor.issuetracker.data.dtos.section;

import me.yavor.issuetracker.data.entities.section.Section;

import java.util.UUID;

/** A section as the sidebar shows it for the signed-in user (type SidebarSection). */
public record SidebarSectionResponse(UUID id, UUID workspaceId, String name, String key, String icon,
                                     String description, UUID defaultRoleId, boolean pinned, String roleName) {
    public static SidebarSectionResponse of(Section section, boolean pinned, String roleName) {
        return new SidebarSectionResponse(section.getId(), section.getWorkspaceId(), section.getName(),
                section.getSectionKey(), section.getIcon(), section.getDescription(), section.getDefaultRoleId(),
                pinned, roleName);
    }
}
