package me.yavor.issuetracker.data.services.live;

import me.yavor.issuetracker.utils.exceptions.ExceptionLogger;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One open browser connection. It starts unsigned; the first valid token signs it in and each later token extends
 * it. Sending is thread-safe (the session is wrapped by the handler), the state is guarded by this object.
 */
final class LiveConnection {
    private final WebSocketSession session;
    private final Instant connectedAt;
    private final Set<LiveSubscription> subscriptions = new HashSet<>();
    private final Map<UUID, LiveDocSession> docs = new HashMap<>();
    private UUID userId;
    private Instant tokenExpiresAt;

    LiveConnection(WebSocketSession session, Instant connectedAt) {
        this.session = session;
        this.connectedAt = connectedAt;
    }

    String id() {
        return session.getId();
    }

    Instant connectedAt() {
        return connectedAt;
    }

    boolean isOpen() {
        return session.isOpen();
    }

    synchronized UUID userId() {
        return userId;
    }

    synchronized boolean isSignedIn() {
        return userId != null;
    }

    synchronized Instant tokenExpiresAt() {
        return tokenExpiresAt;
    }

    synchronized void signIn(UUID userId, Instant tokenExpiresAt) {
        this.userId = userId;
        this.tokenExpiresAt = tokenExpiresAt;
    }

    synchronized boolean subscribe(LiveSubscription subscription) {
        return subscriptions.add(subscription);
    }

    synchronized boolean unsubscribe(LiveSubscription subscription) {
        return subscriptions.remove(subscription);
    }

    synchronized int subscriptionCount() {
        return subscriptions.size();
    }

    synchronized void openDoc(LiveDocSession doc) {
        docs.put(doc.issueId(), doc);
    }

    /** The opened text of the issue, or null. */
    synchronized LiveDocSession doc(UUID issueId) {
        return docs.get(issueId);
    }

    synchronized LiveDocSession closeDoc(UUID issueId) {
        return docs.remove(issueId);
    }

    synchronized int docCount() {
        return docs.size();
    }

    /** A copy, like {@link #subscriptions()}. */
    synchronized Set<LiveDocSession> docs() {
        return Set.copyOf(docs.values());
    }

    /** A copy: callers go through the subscriptions while others may add or remove. */
    synchronized Set<LiveSubscription> subscriptions() {
        return Set.copyOf(subscriptions);
    }

    /** Sends the text. A connection that cannot be written to is closed; a failure never reaches the caller. */
    void send(String text) {
        try {
            session.sendMessage(new TextMessage(text));
        } catch (IOException | RuntimeException failure) {
            ExceptionLogger.logException(failure);

            close(CloseStatus.SESSION_NOT_RELIABLE);
        }
    }

    void close(CloseStatus status) {
        try {
            session.close(status);
        } catch (IOException | RuntimeException failure) {
            ExceptionLogger.logException(failure);
        }
    }
}
