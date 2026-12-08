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

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The live text of an issue: joining, relaying, storing, compacting and who may do what. */
@SpringBootTest
@AutoConfigureMockMvc
class LiveDocFlowTest {
    private static final long OWNER_CLIENT = 11L;
    private static final long EDITOR_CLIENT = 22L;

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

    private final List<LiveTestClient> clients = new ArrayList<>();
    private TestApp app;
    private TestPerson owner;
    private UUID workspaceId;
    private UUID sectionId;
    private UUID issueId;

    @BeforeEach
    void setUp() throws Exception {
        app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        owner = app.newPerson("Olivia Owner");
        workspaceId = app.createWorkspace(owner);

        ApiResponse section = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Platform", "key", "PLAT", "icon", "folder", "description", ""));
        sectionId = UUID.fromString(section.body().get("id").asString());

        ApiResponse status = app.send(HttpMethod.POST, owner, sectionUrl() + "/statuses",
                Map.of("name", "To do", "color", "#112233"));
        ApiResponse issue = app.send(HttpMethod.POST, owner, sectionUrl() + "/issues",
                Map.of("statusId", status.body().get("id").asString(), "title", "Shared text"));
        issueId = UUID.fromString(issue.body().get("id").asString());
    }

    @AfterEach
    void disconnectEveryone() {
        clients.forEach(LiveTestClient::disconnect);
    }

    @Test
    void joiningAnEmptyTextAnswersWithNoUpdatesAndTheRightToEdit() throws Exception {
        LiveTestClient client = signedIn(owner);

        join(client, OWNER_CLIENT);

        JsonNode state = client.received("doc.state").get(0);
        assertEquals(0, state.get("updates").size());
        assertEquals(0, state.get("seq").asLong());
        assertTrue(state.get("canEdit").asBoolean());
    }

    @Test
    void anUpdateIsStoredAcknowledgedAndRelayedInOrderToTheOthersOnly() throws Exception {
        TestPerson editor = secondEditor();
        LiveTestClient first = signedIn(owner);
        LiveTestClient second = signedIn(editor);
        join(first, OWNER_CLIENT);
        join(second, EDITOR_CLIENT);

        first.send(update("AQID"));
        first.send(update("BAUG"));

        List<JsonNode> acks = first.received("doc.ack");
        assertEquals(2, acks.size());
        assertTrue(acks.get(1).get("seq").asLong() > acks.get(0).get("seq").asLong());

        List<JsonNode> relayed = second.received("doc.update");
        assertEquals(List.of("AQID", "BAUG"), relayed.stream().map(m -> m.get("update").asString()).toList());
        assertEquals(acks.get(0).get("seq").asLong(), relayed.get(0).get("seq").asLong());
        assertTrue(first.received("doc.update").isEmpty());
    }

    @Test
    void aLateJoinerGetsEveryStoredUpdate() throws Exception {
        LiveTestClient first = signedIn(owner);
        join(first, OWNER_CLIENT);
        first.send(update("AQID"));
        first.send(update("BAUG"));

        LiveTestClient late = signedIn(secondEditor());
        join(late, EDITOR_CLIENT);

        JsonNode state = late.received("doc.state").get(0);
        assertEquals(List.of("AQID", "BAUG"), texts(state.get("updates")));
        assertEquals(first.received("doc.ack").get(1).get("seq").asLong(), state.get("seq").asLong());
    }

    @Test
    void aPersonWhoMayOnlyViewCanReadButNotWrite() throws Exception {
        TestPerson viewer = app.newPerson("Vera Viewer");
        app.addMember(workspaceId, viewer, "Member", "ACTIVE");
        LiveTestClient writer = signedIn(owner);
        join(writer, OWNER_CLIENT);
        writer.send(update("AQID"));

        LiveTestClient reader = signedIn(viewer);
        join(reader, EDITOR_CLIENT);
        reader.send(update("BAUG"));

        assertFalse(reader.received("doc.state").get(0).get("canEdit").asBoolean());
        assertEquals(1, reader.received("doc.state").get(0).get("updates").size());
        assertEquals(1, reader.received("error").size());
        assertTrue(writer.received("doc.update").isEmpty());
        assertEquals(1, storedUpdates());
    }

    @Test
    void anotherWorkspaceCannotJoin() throws Exception {
        TestPerson stranger = app.newPerson("Sam Stranger");
        app.createWorkspace(stranger);
        LiveTestClient client = signedIn(stranger);

        join(client, EDITOR_CLIENT);

        assertEquals(1, client.received("error").size());
        assertTrue(client.received("doc.state").isEmpty());
    }

    @Test
    void anUpdateWithoutJoiningOrNotInBase64IsRefused() throws Exception {
        LiveTestClient client = signedIn(owner);

        client.send(update("AQID"));
        join(client, OWNER_CLIENT);
        client.send(update("***"));

        assertEquals(2, client.received("error").size());
        assertEquals(0, storedUpdates());
    }

    @Test
    void anUpdateOverTheSizeLimitIsRefused() throws Exception {
        LiveTestClient client = signedIn(owner);
        join(client, OWNER_CLIENT);

        client.send(update(Base64.getEncoder().encodeToString(new byte[1_048_577])));

        assertEquals(1, client.received("error").size());
        assertEquals(0, storedUpdates());
    }

    @Test
    void cursorsAreRelayedWithTheSendersAccountAndRemovedWhenTheySignOffOrLeave() throws Exception {
        TestPerson editor = secondEditor();
        LiveTestClient first = signedIn(owner);
        LiveTestClient second = signedIn(editor);
        join(first, OWNER_CLIENT);
        join(second, EDITOR_CLIENT);

        first.send("{\"type\":\"doc.awareness\",\"issueId\":\"" + issueId + "\",\"update\":\"Y3Vyc29y\"}");

        JsonNode awareness = second.received("doc.awareness").get(0);
        assertEquals("Y3Vyc29y", awareness.get("update").asString());
        assertEquals(owner.id().toString(), awareness.get("userId").asString());
        assertTrue(first.received("doc.awareness").isEmpty());

        first.send("{\"type\":\"doc.leave\",\"issueId\":\"" + issueId + "\"}");
        second.disconnect();

        assertEquals(OWNER_CLIENT, second.received("doc.gone").get(0).get("clientId").asLong());
    }

    @Test
    void closingTheConnectionTellsTheOthers() throws Exception {
        LiveTestClient first = signedIn(owner);
        LiveTestClient second = signedIn(secondEditor());
        join(first, OWNER_CLIENT);
        join(second, EDITOR_CLIENT);

        second.disconnect();

        assertEquals(EDITOR_CLIENT, first.received("doc.gone").get(0).get("clientId").asLong());
    }

    @Test
    void compactingReplacesTheOldUpdatesButKeepsNewerOnes() throws Exception {
        LiveTestClient client = signedIn(owner);
        join(client, OWNER_CLIENT);
        client.send(update("AQID"));
        client.send(update("BAUG"));
        long firstTwo = client.received("doc.ack").get(1).get("seq").asLong();
        client.send(update("BwgJ"));

        client.send("{\"type\":\"doc.compact\",\"issueId\":\"" + issueId + "\",\"upTo\":" + firstTwo
                + ",\"update\":\"U1RBVEU=\"}");

        LiveTestClient late = signedIn(secondEditor());
        join(late, EDITOR_CLIENT);

        assertTrue(client.received("error").isEmpty());
        assertEquals(List.of("BwgJ", "U1RBVEU="),
                texts(late.received("doc.state").get(0).get("updates")).stream().sorted().toList());
        assertEquals(2, storedUpdates());
    }

    @Test
    void aSnapshotIsCheckedAndSavedAsTheDescription() throws Exception {
        LiveTestClient client = signedIn(owner);
        join(client, OWNER_CLIENT);

        client.send("{\"type\":\"doc.snapshot\",\"issueId\":\"" + issueId + "\",\"json\":"
                + "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"Hello\"}]}]}}");
        client.send("{\"type\":\"doc.snapshot\",\"issueId\":\"" + issueId + "\",\"json\":"
                + "{\"type\":\"doc\",\"content\":[{\"type\":\"script\"}]}}");

        assertEquals(1, client.received("error").size());

        ApiResponse detail = app.get(owner, "/api/workspaces/" + workspaceId + "/issues/by-key/PLAT-1");
        assertTrue(detail.body().get("issue").get("description").toString().contains("Hello"));
    }

    @Test
    void aConnectionHasAtMostSomeOpenTexts() throws Exception {
        LiveTestClient client = signedIn(owner);

        for (int count = 0; count < 4; count++) {
            ApiResponse issue = app.send(HttpMethod.POST, owner, sectionUrl() + "/issues",
                    Map.of("statusId", firstStatusId(), "title", "More " + count));
            String id = issue.body().get("id").asString();
            client.send("{\"type\":\"doc.join\",\"workspaceId\":\"" + workspaceId + "\",\"sectionId\":\"" + sectionId
                    + "\",\"issueId\":\"" + id + "\",\"clientId\":" + OWNER_CLIENT + "}");
        }

        assertEquals(3, client.received("doc.state").size());
        assertEquals(1, client.received("error").size());
    }

    @Test
    void aJoinWithNoUpdatesCarriesTheStoredText() throws Exception {
        app.send(HttpMethod.PATCH, owner, sectionUrl() + "/issues/" + issueId, Map.of("description", Map.of("type", "doc",
                "content", List.of(Map.of("type", "paragraph", "content", List.of(Map.of("type", "text", "text", "Stored")))))));
        LiveTestClient client = signedIn(owner);

        join(client, OWNER_CLIENT);

        JsonNode state = client.received("doc.state").get(0);
        assertTrue(state.get("description").toString().contains("Stored"));

        client.send(update("AQID"));
        LiveTestClient second = signedIn(secondEditor());
        join(second, EDITOR_CLIENT);

        assertTrue(second.received("doc.state").get(0).get("description").isNull());
    }

    @Test
    void theLastPersonToLeaveSavesAVersionOfWhatWasTyped() throws Exception {
        LiveTestClient client = signedIn(owner);
        join(client, OWNER_CLIENT);
        client.send("{\"type\":\"doc.snapshot\",\"issueId\":\"" + issueId + "\",\"json\":"
                + "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"Typed\"}]}]}}");

        assertEquals(0, versionCount());

        client.disconnect();

        assertEquals(1, versionCount());
    }

    @Test
    void restoringAVersionTellsEveryoneWhoHasTheTextOpen() throws Exception {
        LiveTestClient client = signedIn(owner);
        join(client, OWNER_CLIENT);
        client.send("{\"type\":\"doc.snapshot\",\"issueId\":\"" + issueId + "\",\"json\":"
                + "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"Typed\"}]}]}}");
        client.send(update("AQID"));
        client.disconnect();
        String versionId = jdbc.queryForObject("select id::text from issue_description_versions where issue_id = ?",
                String.class, issueId);

        LiveTestClient watcher = signedIn(owner);
        join(watcher, EDITOR_CLIENT);
        ApiResponse restore = app.send(HttpMethod.POST, owner, sectionUrl() + "/issues/" + issueId
                + "/description-versions/" + versionId + "/restore", null);

        assertEquals(204, restore.status());
        assertEquals(1, watcher.received("doc.reset").size());
        assertEquals(0, storedUpdates());
    }

    private long versionCount() {
        return jdbc.queryForObject("select count(*) from issue_description_versions where issue_id = ?", Long.class, issueId);
    }

    private String firstStatusId() throws Exception {
        return app.get(owner, sectionUrl().replace("/sections/" + sectionId, "/sections/by-key/PLAT") + "/board")
                .body().get("statuses").get(0).get("id").asString();
    }

    private TestPerson secondEditor() throws Exception {
        TestPerson editor = app.newPerson("Eddie Editor");
        app.addMember(workspaceId, editor, "Owner", "ACTIVE");

        return editor;
    }

    private void join(LiveTestClient client, long clientId) {
        client.send("{\"type\":\"doc.join\",\"workspaceId\":\"" + workspaceId + "\",\"sectionId\":\"" + sectionId
                + "\",\"issueId\":\"" + issueId + "\",\"clientId\":" + clientId + "}");
    }

    private String update(String base64) {
        return "{\"type\":\"doc.update\",\"issueId\":\"" + issueId + "\",\"update\":\"" + base64 + "\"}";
    }

    private long storedUpdates() {
        Long count = jdbc.queryForObject("select count(*) from issue_doc_updates where issue_id = ?", Long.class,
                issueId);

        return count == null
                ? 0
                : count;
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        array.forEach(node -> texts.add(node.asString()));

        return texts;
    }

    private LiveTestClient signedIn(TestPerson person) throws Exception {
        LiveTestClient client = new LiveTestClient(handler, json);
        clients.add(client);
        client.signIn(person.accessToken());

        assertEquals(1, client.received("ready").size());

        return client;
    }

    private String sectionUrl() {
        return "/api/workspaces/" + workspaceId + "/sections/" + sectionId;
    }
}
