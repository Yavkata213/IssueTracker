package me.yavor.issuetracker.data.services.workspace;

import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;

import java.util.EnumSet;
import java.util.Set;

/**
 * The permissions that come with others, so a role can never allow something without the right to look at it.
 * The same rules as {@code IMPLIED} in the frontend's permissions.ts.
 */
final class ImpliedPermissions {
    private ImpliedPermissions() {
    }

    /** The given permissions plus everything they imply. */
    static Set<PermissionKey> withImplied(Set<PermissionKey> granted) {
        Set<PermissionKey> all = EnumSet.noneOf(PermissionKey.class);
        all.addAll(granted);

        if (anyStartsWith(granted, "workspace.members.")) {
            all.add(PermissionKey.WORKSPACE_MEMBERS_VIEW);
        }

        if (anyStartsWith(granted, "workspace.sections.")) {
            all.add(PermissionKey.WORKSPACE_SECTIONS_VIEW);
        }

        if (granted.stream().anyMatch(permission -> permission.scope() == RoleScope.SECTION)) {
            all.add(PermissionKey.SECTION_VIEW);
        }

        return all;
    }

    private static boolean anyStartsWith(Set<PermissionKey> granted, String prefix) {
        return granted.stream().anyMatch(permission -> permission.key().startsWith(prefix));
    }
}
