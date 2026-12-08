package me.yavor.issuetracker.data.enums;

/** What an audit entry is about (workspace_audit_log.target_type and section_audit_log.entity_type). */
public enum AuditTargetType {
    WORKSPACE,
    MEMBER,
    ROLE,
    SECTION,
    STATUS,
    ISSUE,
    COMMENT,
    CATEGORY,
    INVITATION
}
