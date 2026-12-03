package me.yavor.issuetracker.data.enums;

/** State of a workspace membership (database enum member_status). */
public enum MemberStatus {
    ACTIVE,
    /** Cannot use the workspace; their issues, comments and history stay. */
    DEACTIVATED
}
