package me.yavor.issuetracker.data.services.issue;

import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Settings of the description history, under app.limits.
 *
 * @param descriptionVersionIdle      how long nobody changes the text before a version is saved
 * @param descriptionVersionRetention how long versions are kept
 */
@Validated
@ConfigurationProperties(prefix = "app.limits")
public record VersionProperties(@NotNull @DurationMin(seconds = 1) Duration descriptionVersionIdle,
                                @NotNull @DurationMin(minutes = 1) Duration descriptionVersionRetention) {
}
