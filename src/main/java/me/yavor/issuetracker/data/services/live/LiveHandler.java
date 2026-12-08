package me.yavor.issuetracker.data.services.live;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.enums.LiveTopicType;
import me.yavor.issuetracker.data.services.security.RateLimiter;
import me.yavor.issuetracker.utils.exceptions.ExceptionLogger;
import me.yavor.issuetracker.utils.exceptions.impl.business.BusinessException;
import me.yavor.issuetracker.utils.exceptions.impl.business.TooManyRequestsException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.adapter.NativeWebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import jakarta.websocket.Session;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * The live connection (/api/live). A browser cannot send an Authorization header with a WebSocket, so the handshake
 * is open and the connection proves who it is with its first message, an access token. Nothing works before that
 * (the connection is closed after {@code app.live.auth-timeout}), and a token that runs out closes the connection
 * unless a new one was sent in time, which also repeats the access check of every subscription.
 */
@Component
@RequiredArgsConstructor
class LiveHandler extends TextWebSocketHandler {
    /** Close codes of the 4000 range are free for applications; 4401 tells the browser to sign in again. */
    static final CloseStatus TOKEN_REJECTED = new CloseStatus(4401, "Not signed in");
    static final CloseStatus LIMIT_REACHED = new CloseStatus(4429, "Too many");
    /** Before signing in a message is a token; anything bigger is not from the app. */
    private static final int MAX_UNSIGNED_MESSAGE_BYTES = 4 * 1024;
    /** Signed in: an update of the live text is up to 1 MB, which is a little over 1.3 MB in Base64. */
    private static final int MAX_MESSAGE_BYTES = 1_500_000;
    private static final int SEND_TIME_LIMIT_MILLIS = 2_000;
    private static final int SEND_BUFFER_LIMIT_BYTES = 256 * 1024;
    private static final Duration MESSAGE_WINDOW = Duration.ofMinutes(1);
    private static final String REFUSED = "This is not available.";
    private static final String INVALID = "The message is not valid.";

    private final LiveRegistry liveRegistry;
    private final LiveAccess liveAccess;
    private final LivePresence livePresence;
    private final LiveDocs liveDocs;
    private final LiveProperties liveProperties;
    private final JwtDecoder jwtDecoder;
    private final RateLimiter rateLimiter;
    private final JsonMapper jsonMapper;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        WebSocketSession safeSession = new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MILLIS,
                SEND_BUFFER_LIMIT_BYTES);

        liveRegistry.add(new LiveConnection(safeSession, Instant.now()));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        LiveConnection connection = liveRegistry.find(session.getId());

        if (connection == null) {
            return;
        }

        int limit = connection.isSignedIn()
                ? MAX_MESSAGE_BYTES
                : MAX_UNSIGNED_MESSAGE_BYTES;

        if (message.getPayloadLength() > limit) {
            connection.close(CloseStatus.TOO_BIG_TO_PROCESS);
            return;
        }

        LiveClientMessage request = parse(message.getPayload());

        if (request == null) {
            connection.send(write(LiveNoticeMessage.error(INVALID, null, null)));
            return;
        }

        if (isOverRateLimit(connection, request)) {
            connection.close(LIMIT_REACHED);
            return;
        }

        if ("auth".equals(request.type())) {
            authenticate(session, connection, request);
            return;
        }

        if (!connection.isSignedIn()) {
            connection.close(TOKEN_REJECTED);
            return;
        }

        String type = Objects.requireNonNullElse(request.type(), "");

        if (type.startsWith("doc.")) {
            liveDocs.handle(connection, request);
            return;
        }

        switch (type) {
            case "subscribe" -> subscribe(connection, request);
            case "unsubscribe" -> unsubscribe(connection, request);
            default -> connection.send(write(LiveNoticeMessage.error(INVALID, null, null)));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        LiveConnection connection = liveRegistry.find(session.getId());

        if (connection == null) {
            return;
        }

        liveDocs.closeAll(connection);

        Set<LiveSubscription> followed = liveRegistry.remove(connection);

        followed.stream()
                .filter(subscription -> subscription.topic().type() == LiveTopicType.ISSUE)
                .forEach(subscription -> livePresence.publish(subscription.topic().id()));
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable failure) {
        ExceptionLogger.logException(failure);
    }

    /** Messages of the live text are many (every few keystrokes), so they have a limit of their own. */
    private boolean isOverRateLimit(LiveConnection connection, LiveClientMessage request) {
        boolean isDocMessage = request.type() != null && request.type().startsWith("doc.");
        int maximum = isDocMessage
                ? liveProperties.maxDocMessagesPerMinute()
                : liveProperties.maxMessagesPerMinute();
        String key = isDocMessage
                ? "live-doc:" + connection.id()
                : "live:" + connection.id();

        try {
            rateLimiter.check(key, maximum, MESSAGE_WINDOW);

            return false;
        } catch (TooManyRequestsException tooMany) {
            return true;
        }
    }

    private void authenticate(WebSocketSession session, LiveConnection connection, LiveClientMessage request) {
        Jwt token = decode(request.token());
        UUID userId = userIdOf(token);

        if (userId == null || token.getExpiresAt() == null) {
            connection.close(TOKEN_REJECTED);
            return;
        }

        boolean first = !connection.isSignedIn();

        if (!first && !userId.equals(connection.userId())) {
            connection.close(TOKEN_REJECTED);
            return;
        }

        if (first && liveRegistry.countOfUser(userId) >= liveProperties.maxConnectionsPerUser()) {
            connection.close(LIMIT_REACHED);
            return;
        }

        connection.signIn(userId, token.getExpiresAt());

        if (first) {
            allowLargeMessages(session);
        } else {
            dropRevokedSubscriptions(connection);
            liveDocs.dropRevoked(connection);
        }

        connection.send(write(LiveNoticeMessage.ready()));
    }

    /** Signed in: the connection may now send the larger messages of the live text. */
    private static void allowLargeMessages(WebSocketSession session) {
        if (session instanceof NativeWebSocketSession nativeSession) {
            Session container = nativeSession.getNativeSession(Session.class);

            if (container != null) {
                container.setMaxTextMessageBufferSize(MAX_MESSAGE_BYTES);
            }
        }
    }

    /** The verified token, or null when it is missing, forged or expired. */
    private Jwt decode(String token) {
        if (token == null) {
            return null;
        }

        try {
            return jwtDecoder.decode(token);
        } catch (JwtException rejected) {
            return null;
        }
    }

    /** The user id of the token (its subject), or null. */
    private static UUID userIdOf(Jwt token) {
        if (token == null || token.getSubject() == null) {
            return null;
        }

        try {
            return UUID.fromString(token.getSubject());
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private void subscribe(LiveConnection connection, LiveClientMessage request) {
        LiveSubscription subscription = subscriptionOf(request);

        if (subscription == null) {
            connection.send(write(LiveNoticeMessage.error(INVALID, request.sectionId(), request.issueId())));
            return;
        }

        if (connection.subscriptionCount() >= liveProperties.maxSubscriptions()) {
            connection.send(write(LiveNoticeMessage.error("Too many subscriptions.", request.sectionId(),
                    request.issueId())));
            return;
        }

        try {
            liveAccess.require(connection.userId(), subscription);
        } catch (BusinessException refused) {
            ExceptionLogger.logException(refused);

            connection.send(write(LiveNoticeMessage.error(REFUSED, request.sectionId(), request.issueId())));
            return;
        }

        if (connection.subscribe(subscription)) {
            liveRegistry.follow(connection, subscription.topic());
        }

        // The connection may have closed while the access was checked; then nobody would remove this follower.
        if (!connection.isOpen()) {
            liveRegistry.remove(connection);
            return;
        }

        if (subscription.topic().type() == LiveTopicType.ISSUE) {
            livePresence.publish(subscription.topic().id());
        }
    }

    private void unsubscribe(LiveConnection connection, LiveClientMessage request) {
        LiveSubscription subscription = subscriptionOf(request);

        if (subscription == null || !connection.unsubscribe(subscription)) {
            return;
        }

        liveRegistry.unfollow(connection, subscription.topic());

        if (subscription.topic().type() == LiveTopicType.ISSUE) {
            livePresence.publish(subscription.topic().id());
        }
    }

    /** After a new token: what the user may no longer see is dropped, and the browser is told. */
    private void dropRevokedSubscriptions(LiveConnection connection) {
        for (LiveSubscription subscription : connection.subscriptions()) {
            if (liveAccess.isAllowed(connection.userId(), subscription)) {
                continue;
            }

            connection.unsubscribe(subscription);
            liveRegistry.unfollow(connection, subscription.topic());

            boolean isIssue = subscription.topic().type() == LiveTopicType.ISSUE;
            UUID issueId = isIssue
                    ? subscription.topic().id()
                    : null;

            connection.send(write(LiveNoticeMessage.revoked(subscription.sectionId(), issueId)));

            if (isIssue) {
                livePresence.publish(issueId);
            }
        }
    }

    /** The topic a message names, or null when the message lacks what its topic needs. */
    private static LiveSubscription subscriptionOf(LiveClientMessage request) {
        if (request.topic() == null || request.workspaceId() == null || request.sectionId() == null) {
            return null;
        }

        if (request.topic() == LiveTopicType.SECTION) {
            return new LiveSubscription(new LiveTopic(LiveTopicType.SECTION, request.sectionId()),
                    request.workspaceId(), request.sectionId());
        }

        if (request.issueId() == null) {
            return null;
        }

        return new LiveSubscription(new LiveTopic(LiveTopicType.ISSUE, request.issueId()), request.workspaceId(),
                request.sectionId());
    }

    private LiveClientMessage parse(String payload) {
        try {
            return jsonMapper.readValue(payload, LiveClientMessage.class);
        } catch (JacksonException unreadable) {
            return null;
        }
    }

    private String write(Object message) {
        return jsonMapper.writeValueAsString(message);
    }
}
