package me.yavor.issuetracker.data.repositories.section;

import me.yavor.issuetracker.data.entities.section.SectionAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SectionAuditLogRepository extends JpaRepository<SectionAuditLog, Long> {
}
