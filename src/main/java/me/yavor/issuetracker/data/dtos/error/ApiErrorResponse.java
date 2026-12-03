package me.yavor.issuetracker.data.dtos.error;

import me.yavor.issuetracker.data.enums.ErrorCode;

/**
 * Body of every API error.
 *
 * @param code    what kind of error it is
 * @param message safe to show to the user
 * @param field   the form field at fault, or null
 */
public record ApiErrorResponse(ErrorCode code, String message, String field) {
    public ApiErrorResponse(ErrorCode code, String message) {
        this(code, message, null);
    }
}
