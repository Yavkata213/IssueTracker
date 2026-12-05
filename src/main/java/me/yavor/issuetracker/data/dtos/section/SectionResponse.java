package me.yavor.issuetracker.data.dtos.section;

import me.yavor.issuetracker.data.entities.section.Section;

import java.util.UUID;

/** A section (type Section). */
public record SectionResponse(UUID id, UUID workspaceId, String name, String key, String icon, String description,
                              UUID defaultRoleId) {
    public static SectionResponse of(Section section) {
        return new SectionResponse(section.getId(), section.getWorkspaceId(), section.getName(),
                section.getSectionKey(), section.getIcon(), section.getDescription(), section.getDefaultRoleId());
    }
}
