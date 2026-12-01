package me.yavor.issuetracker.data.services.security.properties;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Settings under app.limits: how many requests are allowed per window.
 *
 * @param signInPerIp    sign-in requests per IP address in one sign-in window
 * @param signInWindow   length of that window
 * @param signUpPerEmail sign-ups per email address in an hour
 * @param mailPerEmail   confirmation and reset emails per address in an hour
 * @param accountPerIp   sign-up, confirmation and reset requests per IP address in an hour
 */
@Validated
@ConfigurationProperties(prefix = "app.limits")
public record RateLimitProperties(@Min(1) int signInPerIp,
                                  @NotNull @DurationMin(seconds = 1) Duration signInWindow,
                                  @Min(1) int signUpPerEmail,
                                  @Min(1) int mailPerEmail,
                                  @Min(1) int accountPerIp) {
    /** The window of the limits that are counted per hour. */
    public static final Duration HOURLY = Duration.ofHours(1);
}
