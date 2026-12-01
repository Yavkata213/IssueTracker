package me.yavor.issuetracker.data.services.security.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings under app.security.
 *
 * @param jwtSecret            signing key of the access tokens, at least 32 bytes (secret)
 * @param accessTokenLifetime  how long an access token is accepted
 * @param refreshTokenLifetime how long a session lives without being used
 * @param cookieSecure         send the refresh cookie over HTTPS only (false for local http)
 */
@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(String jwtSecret,
                                 Duration accessTokenLifetime,
                                 Duration refreshTokenLifetime,
                                 boolean cookieSecure) {
}
