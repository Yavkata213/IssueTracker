package me.yavor.issuetracker.data.services.auth;

import me.yavor.issuetracker.data.dtos.account.SessionResponse;

/** What a sign-in or refresh produces: the response body and the raw refresh token for the cookie. */
public record IssuedSession(SessionResponse response, String refreshToken) {
    @Override
    public String toString() {
        return "IssuedSession[hidden]";
    }
}
