package me.yavor.issuetracker.data.services.live;

import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.utils.accounts.ApiResponse;
import me.yavor.issuetracker.utils.accounts.TestApp;
import me.yavor.issuetracker.utils.accounts.TestPerson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The live connection: signing in, what may be followed, which changes are announced and who is viewing. */
@SpringBootTest
@AutoConfigureMockMvc
class LiveFlowTest {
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
    @Autowired
    private LiveHandler handler;
    @Autowired
    private LiveRegistry registry;
    @Autowired
    private LiveSweeper sweeper;

    private final List<LiveTestClient> clients = new ArrayList<>();
    private TestApp app;
    private TestPerson owner;
    private UUID workspaceId;
    private UUID sectionId;
    private UUID statusId;
    private UUID otherStatusId;
    private UUID issueId;

    @BeforeEach
    void setUp() throws Exception {
        app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        owner = app.newPerson("Olivia Owner");
        workspaceId = app.createWorkspace(owner);

        ApiResponse section = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Platform", "key", "PLAT", "icon", "folder", "description", ""));
        sectionId = UUID.fromString(section.body().get("id").asString());

        statusId = createStatus("To do");
        otherStatusId = createStatus("Doing");

        ApiResponse issue = app.send(HttpMethod.POST, owner, sectionUrl() + "/issues",
                Map.of("statusId", statusId.toString(), "title", "Watched"));
        issueId = UUID.fromString(issue.body().get("id").asString());
    }

    @AfterEach
    void disconnectEveryone() {
        clients.forEach(LiveTestClient::disconnect);
    }

    @Test
    void aConnectionMustSignInBeforeAnythingElse() throws Exception {
        LiveTestClient client = connect();

        client.followSection(workspaceId, sectionId);

        assertEquals(LiveHandler.TOKEN_REJECTED, client.closes().get(0));
    }

    @Test
    void aTokenThatIsNotValidClosesTheConnection() throws Exception {
        LiveTestClient forged = connect();
        forged.signIn("not-a-token");

        LiveTestClient tampered = connect();
        tampered.signIn(owner.accessToken() + "x");

        assertEquals(LiveHandler.TOKEN_REJECTED, forged.closes().get(0));
        assertEquals(LiveHandler.TOKEN_REJECTED, tampered.closes().get(0));
    }

    @Test
    void aSignedInConnectionIsToldWhenAnIssueIsCreatedMovedEditedAndCompleted() throws Exception {
        LiveTestClient client = signedIn(owner);
        client.followSection(workspaceId, sectionId);
        client.forget();

        app.send(HttpMethod.POST, owner, sectionUrl() + "/issues",
                Map.of("statusId", statusId.toString(), "title", "Another"));
        app.send(HttpMethod.PATCH, owner, issueUrl() + "/board-position",
                Map.of("statusId", otherStatusId.toString(), "boardPosition", 500));
        app.send(HttpMethod.PATCH, owner, issueUrl(), Map.of("title", "Renamed"));
        app.send(HttpMethod.PUT, owner, issueUrl() + "/completion", Map.of());
        app.send(HttpMethod.DELETE, owner, issueUrl() + "/completion", null);

        List<String> actions = client.received("change").stream()
                .map(message -> message.get("action").asString())
                .toList();

        assertEquals(List.of("issue.created", "issue.moved", "issue.updated", "issue.completed", "issue.reopened"),
                actions);

        JsonNode moved = client.received("change").get(1);
        assertEquals(sectionId.toString(), moved.get("sectionId").asString());
        assertEquals(issueId.toString(), moved.get("entityId").asString());
        assertEquals("ISSUE", moved.get("entityType").asString());
        assertEquals(owner.id().toString(), moved.get("actorId").asString());
        // Ids only: nothing the person typed is sent.
        assertFalse(moved.toString().contains("Renamed"));
    }

    @Test
    void changesToStatusesAndCategoriesAreAnnouncedThroughTheAuditLog() throws Exception {
        LiveTestClient client = signedIn(owner);
        client.followSection(workspaceId, sectionId);
        client.forget();

        createStatus("Review");

        assertEquals("status.created", client.received("change").get(0).get("action").asString());
    }

    @Test
    void aRefusedChangeIsNotAnnounced() throws Exception {
        LiveTestClient client = signedIn(owner);
        client.followSection(workspaceId, sectionId);
        client.forget();

        ApiResponse refused = app.send(HttpMethod.PATCH, owner, issueUrl() + "/board-position",
                Map.of("statusId", UUID.randomUUID().toString(), "boardPosition", 5));

        assertEquals(400, refused.status());
        assertTrue(client.received("change").isEmpty());
    }

    @Test
    void someoneWhoCannotSeeTheSectionGetsNothing() throws Exception {
        TestPerson outsider = app.newPerson("Otto Outsider");
        LiveTestClient client = signedIn(outsider);

        client.followSection(workspaceId, sectionId);
        client.followIssue(workspaceId, sectionId, issueId);

        app.send(HttpMethod.PATCH, owner, issueUrl(), Map.of("title", "Secret"));

        assertEquals(2, client.received("error").size());
        assertTrue(client.received("change").isEmpty());
        assertTrue(client.received("viewers").isEmpty());
    }

    @Test
    void anotherWorkspacesSectionLooksTheSameAsAMissingOne() throws Exception {
        TestPerson stranger = app.newPerson("Sam Stranger");
        UUID strangerWorkspace = app.createWorkspace(stranger);
        LiveTestClient client = signedIn(stranger);

        client.followSection(strangerWorkspace, sectionId);
        client.followSection(workspaceId, sectionId);

        assertEquals(2, client.received("error").size());
        assertEquals(client.received("error").get(0).get("message").asString(),
                client.received("error").get(1).get("message").asString());
    }

    @Test
    void anIssueFromAnotherSectionCannotBeFollowedThroughThisOne() throws Exception {
        ApiResponse second = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Other", "key", "OTH", "icon", "folder", "description", ""));
        UUID otherSection = UUID.fromString(second.body().get("id").asString());
        LiveTestClient client = signedIn(owner);

        client.followIssue(workspaceId, otherSection, issueId);

        assertEquals(1, client.received("error").size());
        assertTrue(client.received("viewers").isEmpty());
    }

    @Test
    void everyoneOnAnIssueSeesWhoHasItOpen() throws Exception {
        TestPerson colleague = app.newPerson("Carl Colleague");
        app.addMember(workspaceId, colleague, "Member", "ACTIVE");
        LiveTestClient first = signedIn(owner);
        LiveTestClient second = signedIn(colleague);

        first.followIssue(workspaceId, sectionId, issueId);
        second.followIssue(workspaceId, sectionId, issueId);

        List<JsonNode> latest = first.received("viewers");
        assertEquals(Set.of("Olivia Owner", "Carl Colleague"), Set.copyOf(names(latest.get(latest.size() - 1))));

        second.disconnect();
        latest = first.received("viewers");
        assertEquals(List.of("Olivia Owner"), names(latest.get(latest.size() - 1)));
    }

    @Test
    void thePageOfTheSamePersonInTwoTabsCountsOnce() throws Exception {
        LiveTestClient first = signedIn(owner);
        LiveTestClient second = signedIn(owner);

        first.followIssue(workspaceId, sectionId, issueId);
        second.followIssue(workspaceId, sectionId, issueId);

        List<JsonNode> latest = first.received("viewers");
        assertEquals(1, names(latest.get(latest.size() - 1)).size());
    }

    @Test
    void leavingAnIssueRemovesThePersonFromItsViewers() throws Exception {
        TestPerson colleague = app.newPerson("Carl Colleague");
        app.addMember(workspaceId, colleague, "Member", "ACTIVE");
        LiveTestClient first = signedIn(owner);
        LiveTestClient second = signedIn(colleague);
        first.followIssue(workspaceId, sectionId, issueId);
        second.followIssue(workspaceId, sectionId, issueId);

        second.leaveIssue(workspaceId, sectionId, issueId);

        List<JsonNode> latest = first.received("viewers");
        assertEquals(List.of("Olivia Owner"), names(latest.get(latest.size() - 1)));
    }

    @Test
    void aNewTokenOfAnotherPersonClosesTheConnection() throws Exception {
        TestPerson colleague = app.newPerson("Carl Colleague");
        LiveTestClient client = signedIn(owner);

        client.signIn(colleague.accessToken());

        assertEquals(LiveHandler.TOKEN_REJECTED, client.closes().get(0));
    }

    @Test
    void aNewTokenOfTheSamePersonKeepsTheConnection() throws Exception {
        LiveTestClient client = signedIn(owner);
        client.followSection(workspaceId, sectionId);

        client.signIn(owner.accessToken());

        assertTrue(client.closes().isEmpty());
        assertEquals(2, client.received("ready").size());
    }

    @Test
    void aConnectionThatNeverSignsInIsClosedAfterTheTimeout() {
        WebSocketSessionStub stub = new WebSocketSessionStub();
        LiveConnection stale = new LiveConnection(stub.session(), Instant.now().minus(Duration.ofMinutes(1)));
        registry.add(stale);

        sweeper.closeExpired();

        assertEquals(LiveHandler.TOKEN_REJECTED, stub.closes().get(0));
        registry.remove(stale);
    }

    @Test
    void aConnectionWhoseTokenRanOutIsClosed() {
        WebSocketSessionStub stub = new WebSocketSessionStub();
        LiveConnection expired = new LiveConnection(stub.session(), Instant.now());
        expired.signIn(owner.id(), Instant.now().minusSeconds(1));
        registry.add(expired);

        sweeper.closeExpired();

        assertEquals(LiveHandler.TOKEN_REJECTED, stub.closes().get(0));
        registry.remove(expired);
    }

    @Test
    void aUserCannotOpenMoreConnectionsThanTheLimit() throws Exception {
        for (int count = 0; count < 10; count++) {
            signedIn(owner);
        }

        LiveTestClient eleventh = connect();
        eleventh.signIn(owner.accessToken());

        assertEquals(LiveHandler.LIMIT_REACHED, eleventh.closes().get(0));
    }

    @Test
    void aConnectionCannotFollowMoreTopicsThanTheLimit() throws Exception {
        LiveTestClient client = signedIn(owner);
        client.followSection(workspaceId, sectionId);

        for (char letter = 'A'; letter < 'J'; letter++) {
            ApiResponse section = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                    Map.of("name", "Extra " + letter, "key", "X" + letter, "icon", "folder", "description", ""));
            client.followSection(workspaceId, UUID.fromString(section.body().get("id").asString()));
        }

        assertTrue(client.received("error").isEmpty());

        client.followSection(workspaceId, UUID.fromString(app.send(HttpMethod.POST, owner,
                "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "One too many", "key", "XZ", "icon", "folder", "description", "")).body().get("id").asString()));

        assertEquals(1, client.received("error").size());
    }

    @Test
    void aConnectionThatSendsTooMuchIsClosed() throws Exception {
        LiveTestClient client = signedIn(owner);

        for (int count = 0; count < 130; count++) {
            client.send("{\"type\":\"nonsense\"}");
        }

        assertTrue(client.closes().contains(LiveHandler.LIMIT_REACHED));
    }

    @Test
    void unreadableMessagesAreAnsweredWithAnErrorNotAClose() throws Exception {
        LiveTestClient client = signedIn(owner);

        client.send("not json");
        client.send("{\"type\":\"subscribe\"}");

        assertEquals(2, client.received("error").size());
        assertTrue(client.closes().isEmpty());
    }

    private LiveTestClient connect() throws Exception {
        LiveTestClient client = new LiveTestClient(handler, json);
        clients.add(client);

        return client;
    }

    private LiveTestClient signedIn(TestPerson person) throws Exception {
        LiveTestClient client = connect();
        client.signIn(person.accessToken());

        assertEquals(1, client.received("ready").size());

        return client;
    }

    private static List<String> names(JsonNode viewersMessage) {
        List<String> names = new ArrayList<>();

        for (JsonNode viewer : viewersMessage.get("viewers")) {
            names.add(viewer.get("displayName").asString());
        }

        return names;
    }

    private UUID createStatus(String name) throws Exception {
        ApiResponse status = app.send(HttpMethod.POST, owner, sectionUrl() + "/statuses",
                Map.of("name", name, "color", "#112233"));

        return UUID.fromString(status.body().get("id").asString());
    }

    private String sectionUrl() {
        return "/api/workspaces/" + workspaceId + "/sections/" + sectionId;
    }

    private String issueUrl() {
        return sectionUrl() + "/issues/" + issueId;
    }
}
