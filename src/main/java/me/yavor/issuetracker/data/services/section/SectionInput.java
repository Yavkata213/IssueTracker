package me.yavor.issuetracker.data.services.section;

import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** The rules for what a person types when creating or editing a section. They match the frontend's limits. */
final class SectionInput {
    static final int MAX_NAME = 60;
    static final int MAX_DESCRIPTION = 280;
    private static final Pattern KEY = Pattern.compile("^[A-Z]{2,5}$");
    /** The fixed icon set of the section picker (src/utils/sectionIcons.ts). Keep both lists the same. */
    private static final List<String> ICONS = List.of(
            "laptop", "apartment", "build", "groups", "account_balance", "home", "shield", "star", "bolt", "flag",
            "folder", "cloud", "lock", "favorite", "work", "person", "chat_bubble", "code", "dns", "check_circle",
            "info", "event", "lightbulb", "school");

    private SectionInput() {
    }

    static String requireName(String name) {
        String trimmed = name.strip();

        if (trimmed.isEmpty()) {
            throw new InvalidInputException("Section name is required.", "name");
        }

        if (trimmed.length() > MAX_NAME) {
            throw new InvalidInputException("Section name must be at most %d characters.".formatted(MAX_NAME), "name");
        }

        return trimmed;
    }

    /** The trimmed description, or null when there is none. */
    static String cleanDescription(String description) {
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

    /** The key in capitals: 2 to 5 letters. */
    static String requireKey(String key) {
        String normalized = key.strip().toUpperCase(Locale.ROOT);

        if (!KEY.matcher(normalized).matches()) {
            throw new InvalidInputException("The key must be 2 to 5 capital letters.", "key");
        }

        return normalized;
    }

    static String requireIcon(String icon) {
        if (!ICONS.contains(icon)) {
            throw new InvalidInputException("Unknown icon.", "icon");
        }

        return icon;
    }
}
