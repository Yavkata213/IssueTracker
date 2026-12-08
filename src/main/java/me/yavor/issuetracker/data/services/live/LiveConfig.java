package me.yavor.issuetracker.data.services.live;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/** Registers the live connection. The path is open to the handshake; the connection signs in with its first message. */
@Configuration
@EnableWebSocket
@EnableScheduling
@EnableConfigurationProperties(LiveProperties.class)
@RequiredArgsConstructor
public class LiveConfig implements WebSocketConfigurer {
    public static final String PATH = "/api/live";

    private final LiveHandler liveHandler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // No allowed origins are listed: only a page of this same address may connect (the browser sends its origin).
        registry.addHandler(liveHandler, PATH);
    }
}
