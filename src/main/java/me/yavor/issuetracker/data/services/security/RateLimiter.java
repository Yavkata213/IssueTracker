package me.yavor.issuetracker.data.services.security;

import me.yavor.issuetracker.data.services.security.properties.RateLimitProperties;
import me.yavor.issuetracker.utils.exceptions.impl.business.TooManyRequestsException;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Allows a number of requests per key within a sliding window of time. Kept in memory: right for one
 * running instance, and forgotten on restart. Several instances would need a shared store.
 */
@Component
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimiter {
    /** Expired windows are removed once this many keys are tracked. */
    private static final int CLEANUP_THRESHOLD = 10_000;

    private final Map<String, RequestWindow> requestWindows = new ConcurrentHashMap<>();

    /**
     * Records a request for the key. A key is always checked with the same window length.
     *
     * @throws TooManyRequestsException when the window already holds the maximum number of requests
     */
    public void check(String key, int maxRequests, Duration windowLength) {
        Instant now = Instant.now();

        removeExpiredWindows(now);

        AtomicBoolean accepted = new AtomicBoolean();

        // Everything that touches a window runs inside compute, which is atomic per key.
        requestWindows.compute(key, (ignored, existing) -> {
            RequestWindow window = existing != null
                    ? existing
                    : new RequestWindow(windowLength);

            accepted.set(window.tryRecord(now, maxRequests));

            return window;
        });

        if (!accepted.get()) {
            throw new TooManyRequestsException("Too many attempts. Try again later.");
        }
    }

    private void removeExpiredWindows(Instant now) {
        if (requestWindows.size() < CLEANUP_THRESHOLD) {
            return;
        }

        for (String key : requestWindows.keySet()) {
            // Returning null removes the entry.
            requestWindows.computeIfPresent(key, (ignored, window) -> window.isExpired(now)
                    ? null
                    : window);
        }
    }
}
