package me.yavor.issuetracker.data.services.issue;

import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;

/** The rules for what a person types for an issue. They match the frontend's limits. */
final class IssueInput {
    static final int MAX_TITLE = 200;
    static final int MAX_EFFORT_HOURS = 999;

    private IssueInput() {
    }

    static String requireTitle(String title) {
        String trimmed = title.strip();

        if (trimmed.isEmpty()) {
            throw new InvalidInputException("Title is required.", "title");
        }

        if (trimmed.length() > MAX_TITLE) {
            throw new InvalidInputException("Title must be at most %d characters.".formatted(MAX_TITLE), "title");
        }

        return trimmed;
    }
}
