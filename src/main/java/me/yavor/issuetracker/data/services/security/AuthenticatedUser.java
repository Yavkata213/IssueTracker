package me.yavor.issuetracker.data.services.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.UUID;

/** The signed-in user. The id always comes from the verified access token, never from the request. */
public final class AuthenticatedUser {
    private AuthenticatedUser() {
    }

    public static UUID idOf(Jwt token) {
        return UUID.fromString(token.getSubject());
    }
}
