package me.yavor.issuetracker.data.enums;

/** What happened, as written to workspace_audit_log.action. New actions are added with their feature. */
public enum WorkspaceAuditAction {
    WORKSPACE_CREATED("workspace.created"),
    WORKSPACE_UPDATED("workspace.updated"),
    SECTION_CREATED("section.created"),
    ROLE_CREATED("role.created"),
    ROLE_UPDATED("role.updated"),
    ROLE_DELETED("role.deleted"),
    MEMBER_ROLE_CHANGED("member.role.changed");

    private final String value;

    WorkspaceAuditAction(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }
}
