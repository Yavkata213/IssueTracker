package me.yavor.issuetracker.data.services.security;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.services.security.properties.SecurityProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * The cookie that carries the refresh token. HttpOnly (scripts cannot read it), SameSite=Strict
 * (other sites cannot make the browser send it) and only sent to the account endpoints.
 */
@Component
@RequiredArgsConstructor
public class RefreshCookie {
    public static final String NAME = "refresh_token";
    private static final String PATH = "/api/auth";

    private final SecurityProperties securityProperties;

    public ResponseCookie create(String token) {
        return build(token, securityProperties.refreshTokenLifetime());
    }

    /** Tells the browser to delete the cookie. */
    public ResponseCookie clear() {
        return build("", Duration.ZERO);
    }

    private ResponseCookie build(String value, Duration maxAge) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(securityProperties.cookieSecure())
                .sameSite("Strict")
                .path(PATH)
                .maxAge(maxAge)
                .build();
    }
}
