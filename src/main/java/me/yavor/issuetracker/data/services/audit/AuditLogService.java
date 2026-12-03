package me.yavor.issuetracker.data.services.audit;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.workspace.WorkspaceAuditLog;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.WorkspaceAuditAction;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceAuditLogRepository;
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
