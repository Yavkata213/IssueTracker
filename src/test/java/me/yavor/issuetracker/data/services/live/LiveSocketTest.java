package me.yavor.issuetracker.data.services.live;

import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.utils.accounts.ApiResponse;
import me.yavor.issuetracker.utils.accounts.TestApp;
import me.yavor.issuetracker.utils.accounts.TestPerson;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** The live connection over a real WebSocket: the open handshake, the first-message sign-in and a change arriving. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class LiveSocketTest {
    @LocalServerPort
    private int port;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void aBrowserWithoutAHeaderSignsInWithItsFirstMessageAndHearsChanges() throws Exception {
        TestApp app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        TestPerson owner = app.newPerson("Olivia Owner");
        UUID workspaceId = app.createWorkspace(owner);
        ApiResponse section = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Platform", "key", "PLAT", "icon", "folder", "description", ""));
        UUID sectionId = UUID.fromString(section.body().get("id").asString());

        QueueingSocketHandler browser = new QueueingSocketHandler();
        WebSocketSession socket = new StandardWebSocketClient()
                .execute(browser, "ws://localhost:" + port + "/api/live")
                .get(10, TimeUnit.SECONDS);

        socket.sendMessage(new TextMessage("{\"type\":\"auth\",\"token\":\"" + owner.accessToken() + "\"}"));
        assertEquals("ready", type(browser.next()));

        socket.sendMessage(new TextMessage("{\"type\":\"subscribe\",\"topic\":\"SECTION\",\"workspaceId\":\""
                + workspaceId + "\",\"sectionId\":\"" + sectionId + "\"}"));

        // The subscription is made on the server thread of the socket; the status is created after it is known.
        JsonNode change = waitForChange(app, owner, workspaceId, sectionId, browser);

        assertEquals("status.created", change.get("action").asString());
        assertEquals(sectionId.toString(), change.get("sectionId").asString());

        socket.close();
    }

    @Test
    void aConnectionThatSendsNoTokenIsRefused() throws Exception {
        QueueingSocketHandler browser = new QueueingSocketHandler();
        WebSocketSession socket = new StandardWebSocketClient()
                .execute(browser, "ws://localhost:" + port + "/api/live")
                .get(10, TimeUnit.SECONDS);

        socket.sendMessage(new TextMessage("{\"type\":\"subscribe\"}"));

        assertNotNull(browser.nextClose());
    }

    @Test
    void aLargeUpdateOfTheLiveTextArrivesWhole() throws Exception {
        TestApp app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        TestPerson owner = app.newPerson("Olivia Owner");
        UUID workspaceId = app.createWorkspace(owner);
        ApiResponse section = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Platform", "key", "PLAT", "icon", "folder", "description", ""));
        UUID sectionId = UUID.fromString(section.body().get("id").asString());
        ApiResponse status = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId
                + "/statuses", Map.of("name", "To do", "color", "#112233"));
        ApiResponse issue = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId
                + "/issues", Map.of("statusId", status.body().get("id").asString(), "title", "Big"));
        String issueId = issue.body().get("id").asString();

        QueueingSocketHandler browser = new QueueingSocketHandler();
        WebSocketSession socket = new StandardWebSocketClient()
                .execute(browser, "ws://localhost:" + port + "/api/live")
                .get(10, TimeUnit.SECONDS);
        socket.sendMessage(new TextMessage("{\"type\":\"auth\",\"token\":\"" + owner.accessToken() + "\"}"));
        assertEquals("ready", type(browser.next()));
        socket.sendMessage(new TextMessage("{\"type\":\"doc.join\",\"workspaceId\":\"" + workspaceId + "\",\"sectionId\":\""
                + sectionId + "\",\"issueId\":\"" + issueId + "\",\"clientId\":7}"));
        assertEquals("doc.state", type(browser.next()));

        // 300 KB of bytes is 400 KB of Base64: far over the 8 KB a WebSocket message may be before the sign-in.
        String update = Base64.getEncoder().encodeToString(new byte[300_000]);
        socket.sendMessage(new TextMessage("{\"type\":\"doc.update\",\"issueId\":\"" + issueId + "\",\"update\":\"" + update
                + "\"}"));

        assertEquals("doc.ack", type(browser.next()));

        socket.close();
    }

    /** Subscribing is not acknowledged, so a status is created until its announcement arrives (at most a few tries). */
    private JsonNode waitForChange(TestApp app, TestPerson owner, UUID workspaceId, UUID sectionId,
                                   QueueingSocketHandler browser) throws Exception {
        for (int attempt = 0; attempt < 5; attempt++) {
            app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId + "/statuses",
                    Map.of("name", "Status " + attempt, "color", "#112233"));

            String message = browser.next();

            if (message != null) {
                return json.readTree(message);
            }
        }

        throw new AssertionError("No change arrived");
    }

    private String type(String message) {
        assertNotNull(message);

        return json.readTree(message).get("type").asString();
    }
}
