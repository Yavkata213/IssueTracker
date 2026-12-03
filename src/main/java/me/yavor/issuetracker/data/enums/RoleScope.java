package me.yavor.issuetracker.data.enums;

/**
 * Where a role applies (database enum role_scope). A WORKSPACE role is global: it applies in the
 * whole workspace. A SECTION role belongs to one section.
 */
public enum RoleScope {
    WORKSPACE,
    SECTION
}
