package me.yavor.issuetracker.data.services.workspace;

import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;

import java.util.List;

/**
 * The workspace roles every new workspace starts with. Everything else (more roles, sections and
 * their roles) is made by the people who use the workspace.
 */
final class DefaultWorkspaceRoles {
    static final String OWNER_NAME = "Owner";
    static final String OWNER_DESCRIPTION = "Full control of the workspace. Cannot be changed or deleted.";
    static final String MEMBER_NAME = "Member";
    static final String MEMBER_DESCRIPTION =
            "Standard access. Can see every section; what they may do in a section is set there.";

    private DefaultWorkspaceRoles() {
    }

    /** The owner holds every workspace permission. */
    static List<PermissionKey> ownerPermissions() {
        return PermissionKey.ofScope(RoleScope.WORKSPACE);
    }

    /** New members see all sections; an admin can take this away from the role. */
    static List<PermissionKey> memberPermissions() {
        return List.of(PermissionKey.WORKSPACE_SECTIONS_VIEW);
    }
}
