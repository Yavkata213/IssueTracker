package me.yavor.issuetracker.data.dtos.issue;

import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;

import java.time.Instant;
import java.util.UUID;

/**
 * A comment (type IssueComment). A deleted comment has an empty body and no author; only its place and its replies
 * remain.
 */
public record CommentResponse(UUID id, UUID issueId, UserSummaryResponse author, UUID parentCommentId, String body,
                              Instant createdAt, Instant editedAt, Instant deletedAt) {
}
