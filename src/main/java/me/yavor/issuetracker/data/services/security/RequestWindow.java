package me.yavor.issuetracker.data.services.security;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The accepted requests of one {@link RateLimiter} key that still count, oldest first. Not thread-safe
 * by itself: the limiter only touches a window inside the atomic compute methods of its map.
 */
final class RequestWindow {
    private final Duration length;
    private final Deque<Instant> requestTimes = new ArrayDeque<>();

    RequestWindow(Duration length) {
        this.length = length;
    }

    /** Records the request unless the window is full. A refused request does not count. */
    boolean tryRecord(Instant now, int maxRequests) {
        while (!requestTimes.isEmpty() && hasLeftWindow(requestTimes.peekFirst(), now)) {
            requestTimes.removeFirst();
        }

        if (requestTimes.size() >= maxRequests) {
            return false;
        }

        requestTimes.addLast(now);

        return true;
    }

    /** True when no request counts anymore. */
    boolean isExpired(Instant now) {
        return requestTimes.isEmpty() || hasLeftWindow(requestTimes.peekLast(), now);
    }

    private boolean hasLeftWindow(Instant requestTime, Instant now) {
        return !requestTime.plus(length).isAfter(now);
    }
}
