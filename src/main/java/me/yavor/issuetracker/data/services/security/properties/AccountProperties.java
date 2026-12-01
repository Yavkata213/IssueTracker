package me.yavor.issuetracker.data.services.security.properties;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Settings under app.accounts: emailed links and the sign-in lock. A missing or unusable value stops
 * the application from starting.
 *
 * @param verificationLinkLifetime how long an email confirmation link works
 * @param resetLinkLifetime        how long a password reset link works
 * @param maxFailedSignIns         wrong passwords after which an email is locked
 * @param lockDuration             how long such a lock lasts
 */
@Validated
@ConfigurationProperties(prefix = "app.accounts")
public record AccountProperties(@NotNull @DurationMin(minutes = 1) Duration verificationLinkLifetime,
                                @NotNull @DurationMin(minutes = 1) Duration resetLinkLifetime,
                                @Min(1) int maxFailedSignIns,
                                @NotNull @DurationMin(minutes = 1) Duration lockDuration) {
}
