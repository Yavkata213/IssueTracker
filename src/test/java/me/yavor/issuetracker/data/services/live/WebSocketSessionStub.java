package me.yavor.issuetracker.data.services.live;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A session that only records how it was closed, for tests that build a connection by hand. */
final class WebSocketSessionStub {
    private final WebSocketSession session = mock(WebSocketSession.class);
    private final List<CloseStatus> closes = new CopyOnWriteArrayList<>();

    WebSocketSessionStub() {
        when(session.getId()).thenReturn(UUID.randomUUID().toString());
        when(session.isOpen()).thenReturn(true);

        try {
            doAnswer(call -> {
                closes.add(call.getArgument(0));

                return null;
            }).when(session).close(any(CloseStatus.class));
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    WebSocketSession session() {
        return session;
    }

    List<CloseStatus> closes() {
        return closes;
    }
}
