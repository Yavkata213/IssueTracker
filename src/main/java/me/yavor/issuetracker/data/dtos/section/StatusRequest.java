package me.yavor.issuetracker.data.dtos.section;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST and PUT /sections/{id}/statuses: the rules for the values are checked by the service. */
public record StatusRequest(
        @NotNull(message = "Name is required.") @Size(max = 200, message = "The name is too long.") String name,
        @NotNull(message = "Choose a colour.") @Size(max = 20, message = "The colour is not valid.") String color) {
}
