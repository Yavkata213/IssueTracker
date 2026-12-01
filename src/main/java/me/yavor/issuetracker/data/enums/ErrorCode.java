package me.yavor.issuetracker.data.enums;

/** The codes the frontend knows (ApiError), plus CONFLICT and UNKNOWN. */
public enum ErrorCode {
    UNAUTHENTICATED,
    FORBIDDEN,
    NOT_FOUND,
    VALIDATION,
    CONFLICT,
    UNKNOWN
}
