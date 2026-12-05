package me.yavor.issuetracker.data.dtos.section;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST and PUT /sections/{id}/categories: the rules for the values are checked by the service. */
public record CategoryRequest(
        @NotNull(message = "Name is required.") @Size(max = 200, message = "The name is too long.") String name,
        @Size(max = 2000, message = "The description is too long.") String description,
        @NotNull(message = "Choose a colour.") @Size(max = 20, message = "The colour is not valid.") String color,
        @NotNull(message = "Say whether the category shows on cards.") Boolean showOnCards,
        @NotNull(message = "Say whether the category is archived.") Boolean isArchived) {
}
