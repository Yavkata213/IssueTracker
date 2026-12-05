package me.yavor.issuetracker.data.dtos.section;

import me.yavor.issuetracker.data.entities.section.Category;

import java.util.UUID;

/** A category with the number of issues that carry it (type CategoryDetail). */
public record CategoryResponse(UUID id, UUID workspaceId, UUID sectionId, String name, String description,
                               String color, boolean showOnCards, boolean isArchived, long issueCount) {
    public static CategoryResponse of(Category category, long issueCount) {
        return new CategoryResponse(category.getId(), category.getWorkspaceId(), category.getSectionId(),
                category.getName(), category.getDescription(), category.getColor(), category.isShowOnCards(),
                category.isArchived(), issueCount);
    }
}
