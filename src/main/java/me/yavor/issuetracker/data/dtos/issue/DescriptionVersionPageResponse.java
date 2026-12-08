package me.yavor.issuetracker.data.dtos.issue;

import java.time.Instant;
import java.util.List;

/** A page of the history, newest first. {@code nextBefore} goes into the next request; null at the end. */
public record DescriptionVersionPageResponse(List<DescriptionVersionResponse> versions, Instant nextBefore) {
}
