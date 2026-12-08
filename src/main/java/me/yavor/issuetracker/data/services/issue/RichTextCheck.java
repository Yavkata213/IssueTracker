package me.yavor.issuetracker.data.services.issue;

import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Decides whether an issue description is acceptable: the editor's JSON with only known nodes and marks, safe
 * links and a limited size. It is never HTML. A picture is an {@code image} node that names an attachment of the
 * issue ({@code attachmentId}) and never carries a URL; that the attachment exists is checked by the service.
 * Mirrors {@code checkRichText} in the frontend (src/utils/richText.ts).
 */
final class RichTextCheck {
    static final int MAX_CHARS = 200_000;
    private static final int MAX_DEPTH = 24;
    private static final int MAX_ALT_LENGTH = 255;
    private static final String IMAGE = "image";
    private static final Set<String> IMAGE_ATTRIBUTES = Set.of("attachmentId", "alt");
    private static final Set<String> NODES = Set.of("doc", "paragraph", "text", "hardBreak", "heading", "bulletList",
            "orderedList", "listItem", "taskList", "taskItem", "blockquote", "codeBlock", "horizontalRule", IMAGE,
            "table", "tableRow", "tableCell", "tableHeader");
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

        if (IMAGE.equals(node.path("type").asString("")) && !isValidImage(node.path("attrs"))) {
            return "A picture in the text is not valid.";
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

    /** Only the attachment id and a short alternative text; no {@code src}, so a picture can never point elsewhere. */
    private static boolean isValidImage(JsonNode attributes) {
        if (!attributes.isObject() || !IMAGE_ATTRIBUTES.containsAll(attributes.propertyNames())) {
            return false;
        }

        JsonNode alt = attributes.path("alt");

        if (attributes.has("alt") && !(alt.isString() && alt.asString().length() <= MAX_ALT_LENGTH)) {
            return false;
        }

        return attachmentIdOf(attributes) != null;
    }

    /** The ids of the attachments the document shows as pictures; empty for no document. Check the document first. */
    static Set<UUID> imageIds(JsonNode document) {
        Set<UUID> ids = new HashSet<>();

        if (document != null) {
            collectImageIds(document, ids);
        }

        return ids;
    }

    private static void collectImageIds(JsonNode node, Set<UUID> ids) {
        if (IMAGE.equals(node.path("type").asString(""))) {
            UUID id = attachmentIdOf(node.path("attrs"));

            if (id != null) {
                ids.add(id);
            }
        }

        for (JsonNode child : node.path("content")) {
            collectImageIds(child, ids);
        }
    }

    /** The id in canonical form (the lenient parser of UUID accepts odd shapes), or null. */
    private static UUID attachmentIdOf(JsonNode attributes) {
        JsonNode value = attributes.path("attachmentId");

        if (!value.isString()) {
            return null;
        }

        try {
            UUID id = UUID.fromString(value.asString());

            return id.toString().equals(value.asString().toLowerCase(Locale.ROOT))
                    ? id
                    : null;
        } catch (IllegalArgumentException failure) {
            return null;
        }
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
