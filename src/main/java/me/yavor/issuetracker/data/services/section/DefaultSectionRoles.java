package me.yavor.issuetracker.data.services.section;

import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;

import java.util.List;

/** The section roles every new section starts with. Everything else is set up by the people who use the section. */
final class DefaultSectionRoles {
    static final String MEMBER_NAME = "Member";
    static final String MEMBER_DESCRIPTION = "Standard access: works on the issues of the section.";
    static final String ADMIN_NAME = "Admin";
    static final String ADMIN_DESCRIPTION = "Full control of the section, its settings and its members.";

    private DefaultSectionRoles() {
    }

    /** What whoever sees the section without a role of their own can do. */
    static List<PermissionKey> memberPermissions() {
        return List.of(
                PermissionKey.ISSUE_CREATE,
                PermissionKey.ISSUE_COMMENT,
                PermissionKey.ISSUE_MOVE);
    }

    /** The creator of the section holds every section permission. */
    static List<PermissionKey> adminPermissions() {
        return PermissionKey.ofScope(RoleScope.SECTION);
    }
}
