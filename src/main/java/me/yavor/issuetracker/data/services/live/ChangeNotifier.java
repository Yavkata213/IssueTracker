package me.yavor.issuetracker.data.services.live;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.LiveAction;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * How a service announces a change to everyone following the section. Call it in the transaction of the change: the
 * announcement is sent after the commit and never when the change is rolled back. Audited changes are announced by
 * {@code AuditLogService} already.
 */
@Component
@RequiredArgsConstructor
public class ChangeNotifier {
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(propagation = Propagation.MANDATORY)
    public void changed(UUID workspaceId, UUID sectionId, LiveAction action, AuditTargetType entityType,
                        UUID entityId, UUID actorId) {
        changed(workspaceId, sectionId, action.value(), entityType, entityId, actorId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void changed(UUID workspaceId, UUID sectionId, String action, AuditTargetType entityType, UUID entityId,
                        UUID actorId) {
        eventPublisher.publishEvent(new ChangeEvent(workspaceId, sectionId, action, entityType, entityId, actorId));
    }
}
