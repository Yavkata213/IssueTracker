package me.yavor.issuetracker.data.services.security;

import me.yavor.issuetracker.utils.exceptions.impl.business.TooManyRequestsException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RateLimiterTest {
    private static final Duration LONG = Duration.ofHours(1);
    private static final Duration SHORT = Duration.ofMillis(200);

    private final RateLimiter rateLimiter = new RateLimiter();

    @Test
    void refusesTheRequestAfterTheMaximum() {
        rateLimiter.check("a", 2, LONG);
        rateLimiter.check("a", 2, LONG);

        assertThrows(TooManyRequestsException.class, () -> rateLimiter.check("a", 2, LONG));
    }

    @Test
    void countsEveryKeyOnItsOwn() {
        rateLimiter.check("a", 1, LONG);

        assertDoesNotThrow(() -> rateLimiter.check("b", 1, LONG));
    }

    @Test
    void allowsRequestsAgainOnceTheyLeftTheWindow() throws InterruptedException {
        rateLimiter.check("a", 1, SHORT);
        assertThrows(TooManyRequestsException.class, () -> rateLimiter.check("a", 1, SHORT));

        Thread.sleep(SHORT.toMillis() + 50);

        // The refused request did not count, so the window is free.
        assertDoesNotThrow(() -> rateLimiter.check("a", 1, SHORT));
    }

    @Test
    void cleaningUpKeepsTheRequestsThatStillCount() throws InterruptedException {
        rateLimiter.check("long", 1, LONG);
        for (int i = 0; i < 10_000; i++) {
            rateLimiter.check("short-" + i, 1, SHORT);
        }
        Thread.sleep(SHORT.toMillis() + 50);

        // Enough keys are tracked, so this call removes the expired ones first.
        assertThrows(TooManyRequestsException.class, () -> rateLimiter.check("long", 1, LONG));
    }
}
