package me.yavor.issuetracker.data.services.workspace;

import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;

import java.util.Set;
import java.util.regex.Pattern;

/** The rules for what a person types when creating a workspace. They match the frontend's limits. */
public final class WorkspaceInput {
    static final int MAX_NAME = 60;
    static final int MIN_SLUG = 3;
    static final int MAX_SLUG = 40;

    /** Lower case letters and digits, joined by single hyphens. */
    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

    /** Addresses the application itself may use, so no workspace can take them. */
    private static final Set<String> RESERVED_SLUGS = Set.of(
            "www", "api", "admin", "app", "auth", "mail", "static", "assets", "help", "support", "status");

    private WorkspaceInput() {
    }

    public static String requireName(String name) {
        String trimmed = name.strip();

        if (trimmed.isEmpty()) {
            throw new InvalidInputException("Workspace name is required.", "name");
        }

        if (trimmed.length() > MAX_NAME) {
            throw new InvalidInputException(
                    "Workspace name must be at most %d characters.".formatted(MAX_NAME), "name");
        }

        return trimmed;
    }

    public static String requireSlug(String slug) {
        String trimmed = slug.strip();

        if (trimmed.length() < MIN_SLUG || trimmed.length() > MAX_SLUG || !SLUG.matcher(trimmed).matches()) {
            throw new InvalidInputException("Use %d–%d lowercase letters, digits and hyphens."
                    .formatted(MIN_SLUG, MAX_SLUG), "slug");
        }

        if (RESERVED_SLUGS.contains(trimmed)) {
            throw new InvalidInputException("This URL is reserved. Please choose another one.", "slug");
        }

        return trimmed;
    }
}
