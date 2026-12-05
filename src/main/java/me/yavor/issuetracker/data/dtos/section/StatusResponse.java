package me.yavor.issuetracker.data.dtos.section;

import me.yavor.issuetracker.data.entities.section.Status;

import java.util.UUID;

/** A status with the number of issues in it (type Status; {@code issueCount} is extra for the settings page). */
public record StatusResponse(UUID id, UUID workspaceId, UUID sectionId, String name, String color, int position,
                             long issueCount) {
    public static StatusResponse of(Status status, long issueCount) {
        return new StatusResponse(status.getId(), status.getWorkspaceId(), status.getSectionId(), status.getName(),
                status.getColor(), status.getPosition(), issueCount);
    }
}
