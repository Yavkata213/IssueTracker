package me.yavor.issuetracker.data.repositories.workspace;

import java.time.LocalDateTime;
import java.util.UUID;

/** One audit entry joined with the display name of the person who did it (null once the account is gone). */
public interface AuditEntryRow {
    long getId();

    UUID getActorId();

    String getActorName();

    String getAction();

    String getTargetType();

    UUID getTargetId();

    String getDetails();

    LocalDateTime getCreatedAt();
}
