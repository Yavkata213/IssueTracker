package me.yavor.issuetracker.data.dtos.audit;

import me.yavor.issuetracker.data.repositories.workspace.AuditEntryRow;
import me.yavor.issuetracker.utils.general.DateUtils;

import java.time.Instant;
import java.util.UUID;

/**
 * One line of the audit log. {@code actorName} is null when the account no longer exists; {@code details}
 * is JSON text about what changed (short values only, never personal data) or null. The client address
 * is not part of the response. {@code createdAt} is an instant, so it is sent with a trailing "Z".
 */
public record AuditEntryResponse(long id, UUID actorId, String actorName, String action, String targetType,
                                 UUID targetId, String details, Instant createdAt) {
    public static AuditEntryResponse of(AuditEntryRow row) {
        return new AuditEntryResponse(row.getId(), row.getActorId(), row.getActorName(), row.getAction(),
                row.getTargetType(), row.getTargetId(), row.getDetails(), DateUtils.toInstant(row.getCreatedAt()));
    }
}
