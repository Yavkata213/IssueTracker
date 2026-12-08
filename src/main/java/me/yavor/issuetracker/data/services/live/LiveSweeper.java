package me.yavor.issuetracker.data.services.live;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Closes connections that never signed in in time and those whose token ran out without a new one, and forgets
 * connections that are already closed.
 */
@Component
@RequiredArgsConstructor
class LiveSweeper {
    private final LiveRegistry liveRegistry;
    private final LiveProperties liveProperties;

    @Scheduled(fixedDelayString = "PT5S")
    void closeExpired() {
        Instant now = Instant.now();

        for (LiveConnection connection : liveRegistry.all()) {
            if (!connection.isOpen()) {
                // A close that the handler missed: forget the connection so it is not followed any longer.
                liveRegistry.remove(connection);
            } else if (isExpired(connection, now)) {
                connection.close(LiveHandler.TOKEN_REJECTED);
            }
        }
    }

    private boolean isExpired(LiveConnection connection, Instant now) {
        if (!connection.isSignedIn()) {
            return connection.connectedAt().plus(liveProperties.authTimeout()).isBefore(now);
        }

        return connection.tokenExpiresAt().isBefore(now);
    }
}
