package me.yavor.issuetracker.data.services.mail;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AccountMailsTest {
    @ParameterizedTest
    @CsvSource({
            "PT24H, 24 hours",
            "PT1H, 1 hour",
            "PT1M, 1 minute",
            "PT90M, 90 minutes",
            "PT1M59S, 1 minute"
    })
    void describesALinkLifetime(Duration lifetime, String expected) {
        assertEquals(expected, AccountMails.describe(lifetime));
    }
}
