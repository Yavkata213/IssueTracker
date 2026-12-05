package me.yavor.issuetracker.data.services.workspace;

import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;

/** The search text of the member lists, turned into a LIKE pattern. */
public final class SearchText {
    /** Matches {@code memberSearch} in the frontend's limits. */
    static final int MAX_LENGTH = 100;

    private static final String ESCAPE = "!";

    private SearchText() {
    }

    /**
     * A lower case pattern that matches the text anywhere ({@code %text%}), with LIKE's own characters made
     * literal; the queries declare {@code !} as the escape character. Empty text matches everything.
     */
    public static String likePattern(String search) {
        String text = search == null
                ? ""
                : search.strip().toLowerCase();

        if (text.length() > MAX_LENGTH) {
            throw new InvalidInputException("The search text is too long.", "search");
        }

        return "%" + text.replace(ESCAPE, ESCAPE + ESCAPE)
                .replace("%", ESCAPE + "%")
                .replace("_", ESCAPE + "_") + "%";
    }
}
