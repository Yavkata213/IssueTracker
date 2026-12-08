package me.yavor.issuetracker.data.services.live;

import me.yavor.issuetracker.data.enums.AuditTargetType;

import java.util.UUID;

/**
 * Something changed in a section. Published inside the transaction of the change and delivered once it is
 * committed; it carries ids only, so a client asks the API for what it needs.
 *
 * @param action an audit action or a {@code LiveAction} value, such as {@code issue.moved}
 */
public record ChangeEvent(UUID workspaceId, UUID sectionId, String action, AuditTargetType entityType, UUID entityId,
                          UUID actorId) {
}
