package me.yavor.issuetracker.data.services.live;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** The browser side of a real WebSocket in a test: collects what the server sends and how it closed. */
final class QueueingSocketHandler extends TextWebSocketHandler {
    private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
    private final BlockingQueue<CloseStatus> closes = new LinkedBlockingQueue<>();

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        messages.add(message.getPayload());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        closes.add(status);
    }

    /** The next message, or null when none comes within five seconds. */
    String next() throws InterruptedException {
        return messages.poll(5, TimeUnit.SECONDS);
    }

    CloseStatus nextClose() throws InterruptedException {
        return closes.poll(5, TimeUnit.SECONDS);
    }
}
