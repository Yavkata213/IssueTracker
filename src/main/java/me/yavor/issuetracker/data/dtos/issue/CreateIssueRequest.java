package me.yavor.issuetracker.data.dtos.issue;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** POST /sections/{id}/issues: the status the issue starts in (the column whose + was used) and its title. */
public record CreateIssueRequest(
        @NotNull(message = "Choose a status.") UUID statusId,
        @NotNull(message = "Title is required.") @Size(max = 2000, message = "The title is too long.") String title) {
}
