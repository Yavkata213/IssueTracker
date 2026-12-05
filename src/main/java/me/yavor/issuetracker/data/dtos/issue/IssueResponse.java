package me.yavor.issuetracker.data.dtos.issue;

import me.yavor.issuetracker.data.enums.IssuePriority;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** An issue (type Issue). {@code description} is the editor document, or null. */
public record IssueResponse(UUID id, UUID workspaceId, UUID sectionId, int number, String title, JsonNode description,
                            UUID statusId, IssuePriority priority, Double effortHours, LocalDate dueDate,
                            double boardPosition, UUID createdBy, Instant createdAt, Instant updatedAt,
                            Instant completedAt, UUID completedBy) {
}
