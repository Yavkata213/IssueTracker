package me.yavor.issuetracker.data.enums;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Every key of the permission catalog (table permissions, seeded in V1__init.sql). The keys are
 * part of the contract with the frontend (src/utils/permissions.ts): change them together.
 */
public enum PermissionKey {
    WORKSPACE_SECTIONS_VIEW("workspace.sections.view", RoleScope.WORKSPACE),
    WORKSPACE_SECTIONS_CREATE("workspace.sections.create", RoleScope.WORKSPACE),
    WORKSPACE_SECTIONS_EDIT("workspace.sections.edit", RoleScope.WORKSPACE),
    WORKSPACE_SECTIONS_DELETE("workspace.sections.delete", RoleScope.WORKSPACE),
    WORKSPACE_SECTIONS_AUDIT_VIEW("workspace.sections.audit.view", RoleScope.WORKSPACE),
    WORKSPACE_MEMBERS_VIEW("workspace.members.view", RoleScope.WORKSPACE),
    WORKSPACE_MEMBERS_CREATE("workspace.members.create", RoleScope.WORKSPACE),
    WORKSPACE_MEMBERS_EDIT("workspace.members.edit", RoleScope.WORKSPACE),
    WORKSPACE_MEMBERS_DEACTIVATE("workspace.members.deactivate", RoleScope.WORKSPACE),
    WORKSPACE_MEMBERS_ROLES_ASSIGN("workspace.members.roles.assign", RoleScope.WORKSPACE),
    WORKSPACE_MEMBERS_INVITE("workspace.members.invite", RoleScope.WORKSPACE),
    WORKSPACE_MEMBERS_REMOVE("workspace.members.remove", RoleScope.WORKSPACE),
    WORKSPACE_SETTINGS_EDIT("workspace.settings.edit", RoleScope.WORKSPACE),
    WORKSPACE_SETTINGS_ROLES("workspace.settings.roles", RoleScope.WORKSPACE),

    SECTION_VIEW("section.view", RoleScope.SECTION),
    ISSUE_CREATE("issue.create", RoleScope.SECTION),
    ISSUE_EDIT("issue.edit", RoleScope.SECTION),
    ISSUE_COMMENT("issue.comment", RoleScope.SECTION),
    ISSUE_MOVE("issue.move", RoleScope.SECTION),
    ISSUE_ASSIGN_SELF("issue.assign.self", RoleScope.SECTION),
    ISSUE_ASSIGN_OTHERS("issue.assign.others", RoleScope.SECTION),
    ISSUE_DELETE("issue.delete", RoleScope.SECTION),
    SECTION_SETTINGS_EDIT("section.settings.edit", RoleScope.SECTION),
    SECTION_CATEGORIES_MANAGE("section.categories.manage", RoleScope.SECTION),
    SECTION_STATUSES_MANAGE("section.statuses.manage", RoleScope.SECTION),
    SECTION_AUDIT_VIEW("section.audit.view", RoleScope.SECTION),
    SECTION_MEMBERS_MANAGE("section.members.manage", RoleScope.SECTION);

    private final String key;
    private final RoleScope scope;

    PermissionKey(String key, RoleScope scope) {
        this.key = key;
        this.scope = scope;
    }

    /** The value stored in permissions.key and sent to the frontend. */
    public String key() {
        return key;
    }

    public RoleScope scope() {
        return scope;
    }

    public static Optional<PermissionKey> ofKey(String key) {
        return Arrays.stream(values()).filter(permission -> permission.key.equals(key)).findFirst();
    }

    public static List<PermissionKey> ofScope(RoleScope scope) {
        return Arrays.stream(values()).filter(permission -> permission.scope == scope).toList();
    }
}
