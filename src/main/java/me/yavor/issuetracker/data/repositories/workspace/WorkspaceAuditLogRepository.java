package me.yavor.issuetracker.data.repositories.workspace;

import me.yavor.issuetracker.data.entities.workspace.WorkspaceAuditLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface WorkspaceAuditLogRepository extends JpaRepository<WorkspaceAuditLog, Long> {
    /** The entries of one workspace with an id below {@code before}, newest first. */
    @Query("""
            select l.id as id, l.actorId as actorId, u.displayName as actorName, l.action as action,
                   l.targetType as targetType, l.targetId as targetId, l.details as details, l.createdAt as createdAt
            from WorkspaceAuditLog l left join User u on u.id = l.actorId
            where l.workspaceId = :workspaceId and l.id < :before
            order by l.id desc
            """)
    List<AuditEntryRow> findPage(@Param("workspaceId") UUID workspaceId, @Param("before") long before,
                                 Pageable pageable);
}
