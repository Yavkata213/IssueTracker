package me.yavor.issuetracker.data.services.workspace;

import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/** The rules for what a person types when creating or editing a role. They match the frontend's limits. */
public final class RoleInput {
    static final int MAX_NAME = 40;
    static final int MAX_DESCRIPTION = 200;

    private RoleInput() {
    }

    public static String requireName(String name) {
        String trimmed = name.strip();

        if (trimmed.isEmpty()) {
            throw new InvalidInputException("Role name is required.", "name");
        }

        if (trimmed.length() > MAX_NAME) {
            throw new InvalidInputException("Role name must be at most %d characters.".formatted(MAX_NAME), "name");
        }

        return trimmed;
    }

    /** The trimmed description, or null when there is none. */
    public static String cleanDescription(String description) {
        String trimmed = description == null
                ? ""
                : description.strip();

        if (trimmed.length() > MAX_DESCRIPTION) {
            throw new InvalidInputException(
                    "Description must be at most %d characters.".formatted(MAX_DESCRIPTION), "description");
        }

        return trimmed.isEmpty()
                ? null
                : trimmed;
    }

    /** The permissions a role of the scope may grant, with the ones they imply. Unknown keys are refused. */
    public static Set<PermissionKey> requirePermissions(Collection<String> keys, RoleScope scope) {
        Set<PermissionKey> granted = EnumSet.noneOf(PermissionKey.class);

        for (String key : keys) {
            PermissionKey permission = PermissionKey.ofKey(key)
                    .filter(known -> known.scope() == scope)
                    .orElseThrow(() -> new InvalidInputException("Unknown permission.", "permissionKeys"));

            granted.add(permission);
        }

        return ImpliedPermissions.withImplied(granted);
    }
}
