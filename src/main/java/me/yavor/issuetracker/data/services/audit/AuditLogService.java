package me.yavor.issuetracker.data.services.audit;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.section.SectionAuditLog;
import me.yavor.issuetracker.data.entities.workspace.WorkspaceAuditLog;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.SectionAuditAction;
import me.yavor.issuetracker.data.enums.WorkspaceAuditAction;
import me.yavor.issuetracker.data.repositories.section.SectionAuditLogRepository;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceAuditLogRepository;
import me.yavor.issuetracker.data.services.live.ChangeNotifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

/**
 * Writes the audit log. Every state-changing request records one entry in the same transaction as
 * the change, so the log never shows something that was rolled back and never misses something kept.
 */
@Service
@RequiredArgsConstructor
public class AuditLogService {
    private final WorkspaceAuditLogRepository workspaceAuditLogRepository;
    private final SectionAuditLogRepository sectionAuditLogRepository;
    private final ChangeNotifier changeNotifier;
    private final JsonMapper jsonMapper;

    /** Records a workspace-level event without details. See the longer form. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void workspaceEvent(UUID workspaceId, UUID actorId, WorkspaceAuditAction action,
                               AuditTargetType targetType, UUID targetId, String ipAddress) {
        workspaceEvent(workspaceId, actorId, action, targetType, targetId, ipAddress, Map.of());
    }

    /**
     * Records a workspace-level event. Must run inside the transaction of the change.
     *
     * @param ipAddress the client address, or null; it is stored as an inet value
     * @param details   short facts about the change, such as the old and new name; never long user content or
     *                  personal data. Empty means none.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void workspaceEvent(UUID workspaceId, UUID actorId, WorkspaceAuditAction action,
                               AuditTargetType targetType, UUID targetId, String ipAddress,
                               Map<String, ?> details) {
        WorkspaceAuditLog entry = new WorkspaceAuditLog();
        entry.setWorkspaceId(workspaceId);
        entry.setActorId(actorId);
        entry.setAction(action.value());
        entry.setTargetType(targetType.name());
        entry.setTargetId(targetId);
        entry.setDetails(details.isEmpty()
                ? null
                : jsonMapper.writeValueAsString(details));
        entry.setIpAddress(withoutScope(ipAddress));

        workspaceAuditLogRepository.save(entry);
    }

    /** Records a section-level event that is not about one field. See the longer form. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void sectionEvent(UUID workspaceId, UUID sectionId, UUID actorId, SectionAuditAction action,
                             AuditTargetType entityType, UUID entityId) {
        sectionEvent(workspaceId, sectionId, actorId, action, entityType, entityId, null, null, null);
    }

    /**
     * Records a section-level event. Must run inside the transaction of the change.
     *
     * @param field    the changed field, or null
     * @param oldValue the value before, or null; short values only, never personal data or long user content
     * @param newValue the value after, or null
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void sectionEvent(UUID workspaceId, UUID sectionId, UUID actorId, SectionAuditAction action,
                             AuditTargetType entityType, UUID entityId, String field, Object oldValue,
                             Object newValue) {
        SectionAuditLog entry = new SectionAuditLog();
        entry.setWorkspaceId(workspaceId);
        entry.setSectionId(sectionId);
        entry.setActorId(actorId);
        entry.setAction(action.value());
        entry.setEntityType(entityType.name());
        entry.setEntityId(entityId);
        entry.setField(field);
        entry.setOldValue(asJson(oldValue));
        entry.setNewValue(asJson(newValue));

        sectionAuditLogRepository.save(entry);

        changeNotifier.changed(workspaceId, sectionId, action.value(), entityType, entityId, actorId);
    }

    private String asJson(Object value) {
        return value == null
                ? null
                : jsonMapper.writeValueAsString(value);
    }

    /** An IPv6 link-local address can come with a scope ("fe80::1%eth0"), which an inet column refuses. */
    private static String withoutScope(String address) {
        if (address == null) {
            return null;
        }

        int scope = address.indexOf('%');

        return scope < 0
                ? address
                : address.substring(0, scope);
    }
}
