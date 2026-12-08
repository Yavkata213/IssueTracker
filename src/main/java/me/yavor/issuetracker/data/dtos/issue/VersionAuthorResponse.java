package me.yavor.issuetracker.data.dtos.issue;

import java.util.UUID;

/** Who caused a version to be saved: the name only, never the email. */
public record VersionAuthorResponse(UUID id, String displayName) {
}
