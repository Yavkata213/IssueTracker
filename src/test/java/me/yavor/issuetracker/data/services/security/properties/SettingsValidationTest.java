package me.yavor.issuetracker.data.services.security.properties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/** Unusable account and limit settings stop the application from starting. Needs no database. */
class SettingsValidationTest {
    private static final String[] VALID = {
            "app.accounts.verification-link-lifetime=48h",
            "app.accounts.reset-link-lifetime=30m",
            "app.accounts.max-failed-sign-ins=3",
            "app.accounts.lock-duration=1h",
            "app.limits.sign-in-per-ip=10",
            "app.limits.sign-in-window=2h",
            "app.limits.sign-up-per-email=5",
            "app.limits.mail-per-email=5",
            "app.limits.account-per-ip=20"
    };

    @Configuration
    @EnableConfigurationProperties({AccountProperties.class, RateLimitProperties.class})
    static class Settings {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(Settings.class);

    @Test
    void validValuesAreBound() {
        runner.withPropertyValues(VALID).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(AccountProperties.class).resetLinkLifetime()).isEqualTo(Duration.ofMinutes(30));
            assertThat(context.getBean(RateLimitProperties.class).signInWindow()).isEqualTo(Duration.ofHours(2));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "app.accounts.verification-link-lifetime=0s",
            "app.accounts.reset-link-lifetime=-1h",
            "app.accounts.max-failed-sign-ins=0",
            "app.accounts.lock-duration=30s",
            "app.limits.sign-in-window=0s",
            "app.limits.sign-in-per-ip=0"
    })
    void anUnusableValueStopsTheStart(String property) {
        runner.withPropertyValues(VALID).withPropertyValues(property)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void missingSettingsStopTheStart() {
        runner.run(context -> assertThat(context).hasFailed());
    }
}
