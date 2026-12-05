package me.yavor.issuetracker.data.dtos.section;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST /sections and PATCH /sections/{id}: the general settings of a section. The rules for the values are checked by the service. */
public record SectionRequest(
        @NotNull(message = "Section name is required.") @Size(max = 200, message = "The section name is too long.") String name,
        @NotNull(message = "Enter a key for the section.") @Size(max = 50, message = "The key is too long.") String key,
        @NotNull(message = "Choose an icon.") @Size(max = 50, message = "The icon name is too long.") String icon,
        @Size(max = 2000, message = "The description is too long.") String description) {
}
