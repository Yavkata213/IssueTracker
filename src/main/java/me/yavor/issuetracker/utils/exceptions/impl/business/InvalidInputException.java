package me.yavor.issuetracker.utils.exceptions.impl.business;

/** The request's input is not acceptable (HTTP 400). The message is shown to the user. */
public class InvalidInputException extends BusinessException {
    private final String field;

    public InvalidInputException(String message) {
        this(message, (String) null);
    }

    public InvalidInputException(String message, String field) {
        super(message);
        this.field = field;
    }

    /** The form field at fault, or null when no single field is. */
    public String field() {
        return field;
    }
}
