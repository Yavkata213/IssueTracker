package me.yavor.issuetracker.data.services.live;

import me.yavor.issuetracker.data.enums.AuditTargetType;

import java.util.UUID;

/** Something changed in a followed section; the browser asks the API for what it shows. */
public record LiveChangeMessage(String type, UUID sectionId, String action, AuditTargetType entityType, UUID entityId,
                                UUID actorId) {
    static LiveChangeMessage of(ChangeEvent event) {
        return new LiveChangeMessage("change", event.sectionId(), event.action(), event.entityType(),
                event.entityId(), event.actorId());
    }
}
