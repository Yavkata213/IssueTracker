package me.yavor.issuetracker.utils.accounts;

import tools.jackson.databind.JsonNode;

/** What a test got back: the HTTP status and the JSON body (a missing body is a null node). */
public record ApiResponse(int status, JsonNode body) {
    /** The error code of a refused request, such as VALIDATION or FORBIDDEN. */
    public String code() {
        return body.get("code").asString();
    }

    /** The name of the field a VALIDATION error is about. */
    public String field() {
        return body.get("field").asString();
    }
}
