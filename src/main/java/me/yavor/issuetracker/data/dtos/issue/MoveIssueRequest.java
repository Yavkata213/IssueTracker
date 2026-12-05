package me.yavor.issuetracker.data.dtos.issue;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** PATCH /issues/{id}/board-position: the column and the place inside it. */
public record MoveIssueRequest(
        @NotNull(message = "Choose a status.") UUID statusId,
        @NotNull(message = "Invalid position.") Double boardPosition) {
}
