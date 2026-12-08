package me.yavor.issuetracker.data.dtos.issue;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * POST and PATCH of a comment: the text (at most 5000 characters, as in the frontend's limits) and, for a new
 * comment, the comment it answers. {@code parentCommentId} is ignored when a comment is edited.
 */
public record CommentRequest(
        @NotNull(message = "Comment is required.") @Size(max = 5000, message = "The comment is too long.") String body,
        UUID parentCommentId) {
}
