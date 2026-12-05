package me.yavor.issuetracker.data.services.issue;

import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

/**
 * Decides whether an issue description is acceptable: the editor's JSON with only known nodes and marks, safe
 * links and a limited size. It is never HTML. Pictures are refused until attachments exist. Mirrors
 * {@code checkRichText} in the frontend (src/utils/richText.ts).
 */
final class RichTextCheck {
    static final int MAX_CHARS = 200_000;
    private static final int MAX_DEPTH = 24;
    private static final Set<String> NODES = Set.of("doc", "paragraph", "text", "hardBreak", "heading", "bulletList",
            "orderedList", "listItem", "taskList", "taskItem", "blockquote", "codeBlock", "horizontalRule", "table",
            "tableRow", "tableCell", "tableHeader");
    private static final Set<String> MARKS = Set.of("bold", "italic", "underline", "strike", "code", "link");
    private static final Set<String> LINK_SCHEMES = Set.of("https", "http", "mailto");
    static final String NOT_VALID = "The text is not valid.";
    private static final String NOT_ALLOWED = "The text contains something that is not allowed.";

    private RichTextCheck() {
    }

    /** An error message for the person, or null when the document is fine. */
    static String problemWith(JsonNode document) {
        if (!document.isObject() || !"doc".equals(document.path("type").asString(""))) {
            return NOT_VALID;
        }

        if (document.toString().length() > MAX_CHARS) {
            return "The text is too long.";
        }

        return problemWithNode(document, 0);
    }

    private static String problemWithNode(JsonNode node, int depth) {
        if (depth > MAX_DEPTH) {
            return "The text is nested too deeply.";
        }

        if (!node.isObject() || !NODES.contains(node.path("type").asString(""))) {
            return NOT_ALLOWED;
        }

        if (node.has("text") && !node.get("text").isString()) {
            return NOT_VALID;
        }

        String markProblem = problemWithMarks(node.path("marks"));

        if (markProblem != null) {
            return markProblem;
        }

        for (JsonNode child : node.path("content")) {
            String childProblem = problemWithNode(child, depth + 1);

            if (childProblem != null) {
                return childProblem;
            }
        }

        return null;
    }

    private static String problemWithMarks(JsonNode marks) {
        for (JsonNode mark : marks) {
            String type = mark.path("type").asString("");

            if (!MARKS.contains(type)) {
                return NOT_ALLOWED;
            }

            if ("link".equals(type) && !isSafeLink(mark.path("attrs").path("href"))) {
                return "A link in the text is not allowed.";
            }
        }

        return null;
    }

    private static boolean isSafeLink(JsonNode href) {
        if (!href.isString()) {
            return false;
        }

        try {
            String scheme = new URI(href.asString()).getScheme();

            return scheme != null && LINK_SCHEMES.contains(scheme.toLowerCase(Locale.ROOT));
        } catch (URISyntaxException failure) {
            return false;
        }
    }
}
