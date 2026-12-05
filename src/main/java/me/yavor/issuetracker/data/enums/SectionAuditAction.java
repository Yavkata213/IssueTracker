package me.yavor.issuetracker.data.enums;

/** What happened, as written to section_audit_log.action. New actions are added with their feature. */
public enum SectionAuditAction {
    SECTION_UPDATED("section.updated"),
    ISSUE_CREATED("issue.created"),
    CATEGORY_CREATED("category.created"),
    CATEGORY_UPDATED("category.updated"),
    CATEGORY_DELETED("category.deleted"),
    STATUS_CREATED("status.created"),
    STATUS_UPDATED("status.updated"),
    STATUS_DELETED("status.deleted"),
    STATUS_REORDERED("status.reordered"),
    ROLE_CREATED("role.created"),
    ROLE_UPDATED("role.updated"),
    ROLE_DELETED("role.deleted"),
    MEMBER_ADDED("member.added"),
    MEMBER_REMOVED("member.removed");

    private final String value;

    SectionAuditAction(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }
}
