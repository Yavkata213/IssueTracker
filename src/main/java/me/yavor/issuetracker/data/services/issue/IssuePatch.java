package me.yavor.issuetracker.data.services.issue;

import me.yavor.issuetracker.data.enums.IssuePriority;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The fields of an issue a request wants to change. A field that is absent stays as it is; a field that is
 * present and null clears it (description, effort, due date). Every value is checked for its type here, the
 * rules about what is allowed are checked by the service.
 */
final class IssuePatch {
    private final JsonNode body;

    private IssuePatch(JsonNode body) {
        this.body = body;
    }

    static IssuePatch of(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new InvalidInputException("The request is not valid.");
        }

        return new IssuePatch(body);
    }

    boolean hasTitle() {
        return body.has("title");
    }

    boolean hasDescription() {
        return body.has("description");
    }

    boolean hasStatus() {
        return body.has("statusId");
    }

    boolean hasPriority() {
        return body.has("priority");
    }

    boolean hasCategories() {
        return body.has("categoryIds");
    }

    boolean hasAssignees() {
        return body.has("assigneeIds");
    }

    boolean hasEffort() {
        return body.has("effortHours");
    }

    boolean hasDueDate() {
        return body.has("dueDate");
    }

    /** True when something that needs {@code issue.edit} is changed. */
    boolean editsContent() {
        return hasTitle() || hasDescription() || hasPriority() || hasCategories() || hasEffort() || hasDueDate();
    }

    String title() {
        JsonNode value = body.get("title");

        if (!value.isString()) {
            throw new InvalidInputException("Title is required.", "title");
        }

        return IssueInput.requireTitle(value.asString());
    }

    /** The document, or null to clear it. */
    JsonNode description() {
        JsonNode value = body.get("description");

        if (value.isNull()) {
            return null;
        }

        String problem = RichTextCheck.problemWith(value);

        if (problem != null) {
            throw new InvalidInputException(problem, "description");
        }

        return value;
    }

    UUID statusId() {
        return uuid(body.get("statusId"), "statusId", IssueService.UNKNOWN_STATUS);
    }

    IssuePriority priority() {
        JsonNode value = body.get("priority");

        try {
            return IssuePriority.valueOf(value.asString(""));
        } catch (IllegalArgumentException failure) {
            throw new InvalidInputException("Unknown priority.", "priority");
        }
    }

    Set<UUID> categoryIds() {
        return uuids("categoryIds", "Unknown category.");
    }

    Set<UUID> assigneeIds() {
        return uuids("assigneeIds", "Only members of the section can be assigned.");
    }

    /** The hours, or null to clear them. */
    BigDecimal effortHours() {
        JsonNode value = body.get("effortHours");

        if (value.isNull()) {
            return null;
        }

        if (!value.isNumber()) {
            throw effortProblem();
        }

        BigDecimal hours = value.decimalValue();

        if (hours.signum() < 0 || hours.compareTo(BigDecimal.valueOf(IssueInput.MAX_EFFORT_HOURS)) > 0) {
            throw effortProblem();
        }

        return hours;
    }

    /** The date, or null to clear it. */
    LocalDate dueDate() {
        JsonNode value = body.get("dueDate");

        if (value.isNull()) {
            return null;
        }

        try {
            return LocalDate.parse(value.asString(""));
        } catch (DateTimeParseException failure) {
            throw new InvalidInputException("The due date is not valid.", "dueDate");
        }
    }

    private Set<UUID> uuids(String field, String message) {
        JsonNode value = body.get(field);

        if (!value.isArray()) {
            throw new InvalidInputException(message, field);
        }

        List<UUID> ids = new ArrayList<>();

        for (JsonNode element : value) {
            ids.add(uuid(element, field, message));
        }

        return new LinkedHashSet<>(ids);
    }

    private static UUID uuid(JsonNode value, String field, String message) {
        try {
            return UUID.fromString(value.asString(""));
        } catch (IllegalArgumentException failure) {
            throw new InvalidInputException(message, field);
        }
    }

    private static InvalidInputException effortProblem() {
        return new InvalidInputException(
                "Effort must be between 0 and %d hours.".formatted(IssueInput.MAX_EFFORT_HOURS), "effortHours");
    }
}
