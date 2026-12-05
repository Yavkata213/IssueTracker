package me.yavor.issuetracker.data.services.section;

import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;

import java.util.Locale;
import java.util.regex.Pattern;

/** The rules shared by what a person types for a status or a category. They match the frontend's limits. */
final class SectionItemInput {
    static final int MAX_NAME = 40;
    static final int MAX_DESCRIPTION = 200;
    private static final Pattern COLOR = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    private SectionItemInput() {
    }

    static String requireName(String name) {
        String trimmed = name.strip();

        if (trimmed.isEmpty()) {
            throw new InvalidInputException("Name is required.", "name");
        }

        if (trimmed.length() > MAX_NAME) {
            throw new InvalidInputException("Name must be at most %d characters.".formatted(MAX_NAME), "name");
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

    /** The colour in capitals, {@code #RRGGBB}. */
    static String requireColor(String color) {
        String trimmed = color.strip();

        if (!COLOR.matcher(trimmed).matches()) {
            throw new InvalidInputException("The colour must look like #RRGGBB.", "color");
        }

        return trimmed.toUpperCase(Locale.ROOT);
    }
}
