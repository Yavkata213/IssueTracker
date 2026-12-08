package me.yavor.issuetracker.data.services.issue;

import java.time.Instant;
import java.util.UUID;

/** A description that was changed and has no version of this change yet. */
record PendingVersion(UUID workspaceId, UUID userId, Instant changedAt) {
}
