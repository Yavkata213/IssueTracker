package me.yavor.issuetracker.data.dtos.section;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** PUT /sections/{id}/statuses/order: every status of the section once; the first one becomes the leftmost column. */
public record StatusOrderRequest(
        @NotNull(message = "The status order is not valid.") @Size(max = 200, message = "The status order is not valid.")
        List<UUID> orderedStatusIds) {
}
