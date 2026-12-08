package me.yavor.issuetracker.data.dtos.issue;

import me.yavor.issuetracker.data.enums.DescriptionVersionSource;

import java.time.Instant;
import java.util.UUID;

/** One entry of the version history of a description. {@code createdBy} is null when the account is gone. */
public record DescriptionVersionResponse(UUID id, Instant createdAt, VersionAuthorResponse createdBy,
                                         DescriptionVersionSource source) {
}
