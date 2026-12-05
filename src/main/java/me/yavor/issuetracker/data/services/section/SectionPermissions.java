package me.yavor.issuetracker.data.services.section;

import me.yavor.issuetracker.data.entities.section.Section;

import java.util.Set;
import java.util.UUID;

/**
 * What one user may do in one section they can see.
 *
 * @param keys   every permission key the user holds in the section
 * @param roleId the role those keys come from: the user's own, or the section's default role
 */
public record SectionPermissions(Section section, Set<String> keys, UUID roleId) {
}
