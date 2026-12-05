package me.yavor.issuetracker.data.services.issue;

import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.utils.accounts.ApiResponse;
import me.yavor.issuetracker.utils.accounts.TestApp;
import me.yavor.issuetracker.utils.accounts.TestPerson;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

import static me.yavor.issuetracker.utils.accounts.TestApp.assertRefusedOn;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The board, creating issues, editing them, moving them and marking them done. */
@SpringBootTest
@AutoConfigureMockMvc
class IssueFlowTest {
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

    private TestApp app;
    private TestPerson owner;
    private UUID workspaceId;
    private UUID sectionId;
    private String todo;
    private String done;

    @BeforeEach
    void setUp() throws Exception {
        app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        owner = app.newPerson("Olivia Owner");
        workspaceId = app.createWorkspace(owner);

        ApiResponse created = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Platform", "key", "PLAT", "icon", "folder", "description", ""));
        assertEquals(201, created.status());
        sectionId = UUID.fromString(created.body().get("id").asString());

        todo = createStatus("To do");
        done = createStatus("Done");
    }

    @Test
    void anIssueGetsTheNextNumberAndGoesToTheEndOfItsColumn() throws Exception {
        ApiResponse first = createIssue(todo, "  First  ");
        ApiResponse second = createIssue(todo, "Second");
        ApiResponse other = createIssue(done, "Third");

        assertEquals(201, first.status(), String.valueOf(first.body()));
        assertEquals("First", first.body().get("title").asString());
        assertEquals(1, first.body().get("number").asInt());
        assertEquals(2, second.body().get("number").asInt());
        assertEquals(3, other.body().get("number").asInt());
        assertEquals("NONE", first.body().get("priority").asString());
        assertEquals(owner.id().toString(), first.body().get("createdBy").asString());
        assertTrue(first.body().get("categoryIds").isArray());
        assertEquals(1000.0, first.body().get("boardPosition").asDouble());
        assertEquals(2000.0, second.body().get("boardPosition").asDouble());
        assertEquals(1000.0, other.body().get("boardPosition").asDouble());

        assertEquals(3, jdbc.queryForObject(
                "select count(*) from section_audit_log where section_id = ? and action = 'issue.created' and entity_type = 'ISSUE'",
                Integer.class, sectionId));
    }

    @Test
    void badIssueInputIsRefused() throws Exception {
        assertRefusedOn("title", createIssue(todo, "  "));
        assertRefusedOn("title", createIssue(todo, "x".repeat(201)));
        assertRefusedOn("statusId", createIssue(UUID.randomUUID().toString(), "Title"));

        // A status of another section is unknown here.
        ApiResponse otherSection = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Other", "key", "OTH", "icon", "folder", "description", ""));
        UUID otherId = UUID.fromString(otherSection.body().get("id").asString());
        ApiResponse foreign = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections/" + otherId
                + "/statuses", Map.of("name", "Elsewhere", "color", "#111111"));
        assertRefusedOn("statusId", createIssue(foreign.body().get("id").asString(), "Title"));
    }

    @Test
    void theBoardShowsEverythingTheSectionHas() throws Exception {
        createIssue(todo, "Fix the bug");
        UUID category = createCategory("Bug");
        String issueId = jdbc.queryForObject("select id::text from issues where section_id = ? and number = ?", String.class,
                sectionId, 1);
        assertEquals(200, patch(owner, issueId, Map.of("categoryIds", List.of(category.toString()),
                "assigneeIds", List.of(owner.id().toString()))).status());

        ApiResponse board = app.get(owner, boardUrl("PLAT"));

        assertEquals(200, board.status(), String.valueOf(board.body()));
        assertEquals("PLAT", board.body().get("section").get("key").asString());
        assertEquals("Admin", board.body().get("sectionRoleName").asString());
        assertEquals(List.of("To do", "Done"), TestApp.texts(board.body().get("statuses"), "name"));
        assertEquals(List.of("Bug"), TestApp.texts(board.body().get("categories"), "name"));
        assertEquals(List.of(owner.id().toString()), TestApp.texts(board.body().get("members"), "id"));
        JsonNode issue = board.body().get("issues").get(0);
        assertEquals("Fix the bug", issue.get("title").asString());
        assertEquals(List.of(category.toString()), TestApp.texts(issue.get("categoryIds"), null));
        assertEquals(List.of(owner.id().toString()), TestApp.texts(issue.get("assigneeIds"), null));
        assertTrue(board.body().get("permissions").toString().contains("issue.create"));
    }

    @Test
    void theBoardAndIssuesAreHiddenFromOutsidersAndOldKeysStillWork() throws Exception {
        ApiResponse created = createIssue(todo, "Hidden");
        assertEquals(201, created.status());

        TestPerson stranger = app.newPerson("Stella Stranger");
        assertEquals(404, app.get(stranger, boardUrl("PLAT")).status());
        assertEquals(404, app.get(stranger, issueUrl("PLAT-1")).status());

        assertEquals(404, app.get(owner, boardUrl("NOPE")).status());
        assertEquals(404, app.get(owner, issueUrl("PLAT-99")).status());
        assertEquals(404, app.get(owner, issueUrl("nonsense")).status());

        app.send(HttpMethod.PATCH, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId,
                Map.of("name", "Platform", "key", "CORE", "icon", "folder", "description", ""));

        assertEquals(200, app.get(owner, boardUrl("PLAT")).status());
        ApiResponse byOldKey = app.get(owner, issueUrl("plat-1"));
        assertEquals(200, byOldKey.status());
        assertEquals("CORE", byOldKey.body().get("section").get("key").asString());
    }

    @Test
    void theIssueDetailHasWhatThePageShows() throws Exception {
        createIssue(todo, "Detail");

        ApiResponse detail = app.get(owner, issueUrl("PLAT-1"));

        assertEquals(200, detail.status(), String.valueOf(detail.body()));
        assertEquals("Detail", detail.body().get("issue").get("title").asString());
        assertEquals(owner.id().toString(), detail.body().get("createdBy").get("id").asString());
        assertEquals(List.of(owner.id().toString()), TestApp.texts(detail.body().get("assignableUsers"), "id"));
        assertEquals(0, detail.body().get("comments").size());
        assertEquals(0, detail.body().get("attachments").size());
        assertEquals(0, detail.body().get("activity").size());
    }

    @Test
    void onlyTheGivenFieldsAreChangedAndNullClears() throws Exception {
        String id = issueId(createIssue(todo, "Original"));
        Map<String, Object> text = Map.of("type", "doc", "content", List.of(Map.of("type", "paragraph", "content",
                List.of(Map.of("type", "text", "text", "Hello", "marks",
                        List.of(Map.of("type", "link", "attrs", Map.of("href", "https://example.com"))))))));

        Map<String, Object> body = new HashMap<>();
        body.put("description", text);
        body.put("priority", "HIGH");
        body.put("effortHours", 2.5);
        body.put("dueDate", "2030-01-31");
        ApiResponse updated = patch(owner, id, body);

        assertEquals(200, updated.status(), String.valueOf(updated.body()));
        JsonNode issue = updated.body().get("issue");
        assertEquals("Original", issue.get("title").asString());
        assertEquals("HIGH", issue.get("priority").asString());
        assertEquals(2.5, issue.get("effortHours").asDouble());
        assertEquals("2030-01-31", issue.get("dueDate").asString());
        assertEquals("Hello", issue.get("description").get("content").get(0).get("content").get(0).get("text").asString());

        Map<String, Object> clear = new HashMap<>();
        clear.put("description", null);
        clear.put("effortHours", null);
        clear.put("dueDate", null);
        JsonNode cleared = patch(owner, id, clear).body().get("issue");
        assertTrue(cleared.get("description").isNull());
        assertTrue(cleared.get("effortHours").isNull());
        assertTrue(cleared.get("dueDate").isNull());
        assertEquals("HIGH", cleared.get("priority").asString());
        assertEquals("Original", cleared.get("title").asString());

        assertEquals("Renamed", patch(owner, id, Map.of("title", " Renamed ")).body().get("issue").get("title").asString());
    }

    @Test
    void badIssueFieldsAreRefusedWithTheNameOfTheField() throws Exception {
        String id = issueId(createIssue(todo, "Original"));

        assertRefusedOn("title", patch(owner, id, Map.of("title", " ")));
        assertRefusedOn("priority", patch(owner, id, Map.of("priority", "SOON")));
        assertRefusedOn("effortHours", patch(owner, id, Map.of("effortHours", 1000)));
        assertRefusedOn("effortHours", patch(owner, id, Map.of("effortHours", -1)));
        assertRefusedOn("dueDate", patch(owner, id, Map.of("dueDate", "tomorrow")));
        assertRefusedOn("statusId", patch(owner, id, Map.of("statusId", UUID.randomUUID().toString())));
        assertRefusedOn("categoryIds", patch(owner, id, Map.of("categoryIds", List.of(UUID.randomUUID().toString()))));
        assertRefusedOn("assigneeIds", patch(owner, id, Map.of("assigneeIds", List.of(UUID.randomUUID().toString()))));

        Map<String, Object> javascript = Map.of("type", "doc", "content", List.of(Map.of("type", "paragraph", "content",
                List.of(Map.of("type", "text", "text", "x", "marks",
                        List.of(Map.of("type", "link", "attrs", Map.of("href", "javascript:alert(1)"))))))));
        assertRefusedOn("description", patch(owner, id, Map.of("description", javascript)));
        assertRefusedOn("description", patch(owner, id, Map.of("description", Map.of("type", "doc", "content",
                List.of(Map.of("type", "script"))))));
        assertRefusedOn("description", patch(owner, id, Map.of("description", Map.of("type", "doc", "content",
                List.of(Map.of("type", "image", "attrs", Map.of("attachmentId", UUID.randomUUID().toString())))))));
        assertRefusedOn("description", patch(owner, id, Map.of("description", "<p>html</p>")));

        assertEquals("Original", jdbc.queryForObject("select title from issues where id = ?::uuid", String.class, id));
    }

    @Test
    void changingTheStatusMovesTheIssueToTheEndOfThatColumn() throws Exception {
        createIssue(done, "Already done");
        String id = issueId(createIssue(todo, "Moving"));

        ApiResponse moved = patch(owner, id, Map.of("statusId", done));

        assertEquals(done, moved.body().get("issue").get("statusId").asString());
        assertEquals(2000.0, moved.body().get("issue").get("boardPosition").asDouble());
    }

    @Test
    void assigningWritesTheHistoryAndNeedsSectionMembers() throws Exception {
        String id = issueId(createIssue(todo, "Assign"));
        TestPerson helper = app.newPerson("Hana Helper");
        app.addMember(workspaceId, helper, "Member", "ACTIVE");

        // Not in the section yet.
        assertRefusedOn("assigneeIds", patch(owner, id, Map.of("assigneeIds", List.of(helper.id().toString()))));

        UUID memberRole = jdbc.queryForObject("select id from roles where section_id = ? and name = 'Member'", UUID.class, sectionId);
        assertEquals(201, app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId
                + "/members", Map.of("userId", helper.id().toString(), "roleId", memberRole.toString())).status());

        ApiResponse assigned = patch(owner, id, Map.of("assigneeIds", List.of(helper.id().toString(), owner.id().toString())));
        assertEquals(200, assigned.status(), String.valueOf(assigned.body()));
        assertEquals(Set.of(helper.id().toString(), owner.id().toString()),
                Set.copyOf(TestApp.texts(assigned.body().get("assigneeIds"), null)));

        assertEquals(2, jdbc.queryForObject(
                "select count(*) from assignment_events where issue_id = ?::uuid and event = 'ASSIGNED' and actor_id = ?",
                Integer.class, id, owner.id()));

        patch(owner, id, Map.of("assigneeIds", List.of(owner.id().toString())));
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from assignment_events where issue_id = ?::uuid and event = 'UNASSIGNED' and user_id = ?",
                Integer.class, id, helper.id()));
    }

    @Test
    void editingNeedsPermissionPerField() throws Exception {
        String id = issueId(createIssue(todo, "Protected"));
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");

        // The section's default role may create, comment and move, but not edit or assign.
        assertEquals(403, patch(member, id, Map.of("title", "Hacked")).status());
        assertEquals(403, patch(member, id, Map.of("priority", "LOW")).status());
        assertEquals(200, patch(member, id, Map.of("statusId", done)).status());
        assertEquals(201, createIssue(member, todo, "Mine").status());

        UUID memberRole = jdbc.queryForObject("select id from roles where section_id = ? and name = 'Member'", UUID.class, sectionId);
        app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId + "/members",
                Map.of("userId", member.id().toString(), "roleId", memberRole.toString()));
        assertEquals(403, patch(member, id, Map.of("assigneeIds", List.of(member.id().toString()))).status());

        jdbc.update("""
                insert into role_permissions (role_id, permission_id)
                select ?, p.id from permissions p where p.key = 'issue.assign.self'""", memberRole);
        assertEquals(200, patch(member, id, Map.of("assigneeIds", List.of(member.id().toString()))).status());
        assertEquals(403, patch(member, id, Map.of("assigneeIds", List.of(owner.id().toString()))).status());
    }

    @Test
    void movingNeedsAKnownStatusAndAnIssueOfTheSection() throws Exception {
        String id = issueId(createIssue(todo, "Mover"));

        assertEquals(204, move(owner, id, done, 1500.5).status());
        assertEquals(done, jdbc.queryForObject("select status_id::text from issues where id = ?::uuid", String.class, id));
        assertEquals(1500.5, jdbc.queryForObject("select board_position::float8 from issues where id = ?::uuid", Double.class, id));

        assertRefusedOn("statusId", move(owner, id, UUID.randomUUID().toString(), 1));
        assertEquals(404, move(owner, UUID.randomUUID().toString(), done, 1).status());
        assertEquals(400, move(owner, id, done, 1e15).status());

        TestPerson stranger = app.newPerson("Stella Stranger");
        assertEquals(404, move(stranger, id, done, 1).status());
    }

    @Test
    void completingOnlyChangesTheDoneFlag() throws Exception {
        String id = issueId(createIssue(todo, "Finish"));
        String url = "/api/workspaces/" + workspaceId + "/sections/" + sectionId + "/issues/" + id + "/completion";

        ApiResponse completed = app.send(HttpMethod.PUT, owner, url, null);
        assertEquals(200, completed.status(), String.valueOf(completed.body()));
        assertEquals(owner.id().toString(), completed.body().get("issue").get("completedBy").asString());
        assertTrue(completed.body().get("issue").get("completedAt").asString().endsWith("Z"));
        assertEquals(todo, completed.body().get("issue").get("statusId").asString());

        ApiResponse reopened = app.send(HttpMethod.DELETE, owner, url, null);
        assertTrue(reopened.body().get("issue").get("completedAt").isNull());
        assertTrue(reopened.body().get("issue").get("completedBy").isNull());
    }

    @Test
    void aStatusWithIssuesCannotBeDeleted() throws Exception {
        createIssue(todo, "Stays");

        ApiResponse refused = app.send(HttpMethod.DELETE, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId
                + "/statuses/" + todo, null);

        assertEquals(400, refused.status());
        assertEquals(1, app.get(owner, boardUrl("PLAT")).body().get("statuses").get(0).get("issueCount").asInt());
    }

    @Test
    void issuesCreatedAtTheSameTimeGetDifferentNumbers() throws Exception {
        List<Callable<ApiResponse>> requests = new ArrayList<>();

        for (int index = 0; index < 6; index++) {
            String title = "Parallel " + index;
            requests.add(() -> createIssue(todo, title));
        }

        List<ApiResponse> results = TestApp.inParallel(requests);

        assertTrue(results.stream().allMatch(result -> result.status() == 201));
        assertEquals(Set.of(1, 2, 3, 4, 5, 6), results.stream()
                .map(result -> result.body().get("number").asInt())
                .collect(Collectors.toSet()));
    }

    // ---- helpers ---------------------------------------------------------

    private String createStatus(String name) throws Exception {
        ApiResponse created = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId
                + "/statuses", Map.of("name", name, "color", "#112233"));
        assertEquals(201, created.status());

        return created.body().get("id").asString();
    }

    private UUID createCategory(String name) throws Exception {
        ApiResponse created = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId
                + "/categories", Map.of("name", name, "description", "", "color", "#112233", "showOnCards", true,
                "isArchived", false));
        assertEquals(201, created.status());

        return UUID.fromString(created.body().get("id").asString());
    }

    private ApiResponse createIssue(String statusId, String title) throws Exception {
        return createIssue(owner, statusId, title);
    }

    private ApiResponse createIssue(TestPerson person, String statusId, String title) throws Exception {
        return app.send(HttpMethod.POST, person, "/api/workspaces/" + workspaceId + "/sections/" + sectionId + "/issues",
                Map.of("statusId", statusId, "title", title));
    }

    private ApiResponse patch(TestPerson person, String issueId, Map<String, Object> body) throws Exception {
        return app.send(HttpMethod.PATCH, person, "/api/workspaces/" + workspaceId + "/sections/" + sectionId + "/issues/"
                + issueId, body);
    }

    private ApiResponse move(TestPerson person, String issueId, String statusId, double position) throws Exception {
        return app.send(HttpMethod.PATCH, person, "/api/workspaces/" + workspaceId + "/sections/" + sectionId + "/issues/"
                + issueId + "/board-position", Map.of("statusId", statusId, "boardPosition", position));
    }

    private static String issueId(ApiResponse created) {
        return created.body().get("id").asString();
    }

    private String boardUrl(String key) {
        return "/api/workspaces/" + workspaceId + "/sections/by-key/" + key + "/board";
    }

    private String issueUrl(String key) {
        return "/api/workspaces/" + workspaceId + "/issues/by-key/" + key;
    }
}
