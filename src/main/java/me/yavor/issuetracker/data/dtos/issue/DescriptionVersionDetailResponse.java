package me.yavor.issuetracker.data.dtos.issue;

import me.yavor.issuetracker.data.enums.DescriptionVersionSource;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

/** A saved description with its text (editor JSON, pictures by attachment id). */
public record DescriptionVersionDetailResponse(UUID id, Instant createdAt, VersionAuthorResponse createdBy,
                                               DescriptionVersionSource source, JsonNode content) {
}
