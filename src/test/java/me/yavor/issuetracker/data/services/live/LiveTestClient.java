package me.yavor.issuetracker.data.services.live;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A browser stand-in for the live tests: it talks to the handler directly and records what the server sent. */
final class LiveTestClient {
    private final LiveHandler handler;
    private final JsonMapper json;
    private final WebSocketSession session = mock(WebSocketSession.class);
    private final List<JsonNode> received = new CopyOnWriteArrayList<>();
    private final List<CloseStatus> closes = new CopyOnWriteArrayList<>();

    LiveTestClient(LiveHandler handler, JsonMapper json) throws Exception {
        this.handler = handler;
        this.json = json;

        when(session.getId()).thenReturn(UUID.randomUUID().toString());
        when(session.isOpen()).thenReturn(true);

        doAnswer(call -> {
            WebSocketMessage<?> message = call.getArgument(0);
            received.add(json.readTree(String.valueOf(message.getPayload())));

            return null;
        }).when(session).sendMessage(any());

        doAnswer(call -> {
            closes.add(call.getArgument(0));

            return null;
        }).when(session).close(any(CloseStatus.class));

        handler.afterConnectionEstablished(session);
    }

    WebSocketSession session() {
        return session;
    }

    /** Sends a message as the browser would. */
    void send(String text) {
        handler.handleTextMessage(session, new TextMessage(text));
    }

    void signIn(String token) {
        send("{\"type\":\"auth\",\"token\":\"" + token + "\"}");
    }

    void followSection(UUID workspaceId, UUID sectionId) {
        send("{\"type\":\"subscribe\",\"topic\":\"SECTION\",\"workspaceId\":\"" + workspaceId + "\",\"sectionId\":\""
                + sectionId + "\"}");
    }

    void followIssue(UUID workspaceId, UUID sectionId, UUID issueId) {
        send("{\"type\":\"subscribe\",\"topic\":\"ISSUE\",\"workspaceId\":\"" + workspaceId + "\",\"sectionId\":\""
                + sectionId + "\",\"issueId\":\"" + issueId + "\"}");
    }

    void leaveIssue(UUID workspaceId, UUID sectionId, UUID issueId) {
        send("{\"type\":\"unsubscribe\",\"topic\":\"ISSUE\",\"workspaceId\":\"" + workspaceId + "\",\"sectionId\":\""
                + sectionId + "\",\"issueId\":\"" + issueId + "\"}");
    }

    void disconnect() {
        handler.afterConnectionClosed(session, CloseStatus.NORMAL);
    }

    /** What the server sent with this {@code type}, oldest first. */
    List<JsonNode> received(String type) {
        List<JsonNode> matching = new ArrayList<>();

        for (JsonNode message : received) {
            if (type.equals(message.get("type").asString())) {
                matching.add(message);
            }
        }

        return matching;
    }

    List<CloseStatus> closes() {
        return closes;
    }

    void forget() {
        received.clear();
    }
}
