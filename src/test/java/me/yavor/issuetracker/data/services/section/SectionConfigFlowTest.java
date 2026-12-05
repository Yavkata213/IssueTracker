package me.yavor.issuetracker.data.services.section;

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
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static me.yavor.issuetracker.utils.accounts.TestApp.assertRefusedOn;
import static me.yavor.issuetracker.utils.accounts.TestApp.texts;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The statuses and categories of a section. */
@SpringBootTest
@AutoConfigureMockMvc
class SectionConfigFlowTest {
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

    @BeforeEach
    void setUp() throws Exception {
        app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        owner = app.newPerson("Olivia Owner");
        workspaceId = app.createWorkspace(owner);

        ApiResponse created = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Platform", "key", "PLAT", "icon", "folder", "description", ""));
        assertEquals(201, created.status());
        sectionId = UUID.fromString(created.body().get("id").asString());
    }

    // ---- statuses --------------------------------------------------------

    @Test
    void newStatusesGoToTheEndOfTheBoard() throws Exception {
        String todo = createStatus("  To do ", "#0288d1");
        createStatus("Done", "#2E7D32");

        assertEquals(List.of("To do", "Done"), statusNames());
        assertEquals(List.of("#0288D1", "#2E7D32"), jdbc.queryForList(
                "select color from statuses where section_id = ? order by position", String.class, sectionId));
        assertEquals(List.of(0, 1), jdbc.queryForList(
                "select position from statuses where section_id = ? order by position", Integer.class, sectionId));
        assertEquals(todo, jdbc.queryForObject(
                "select id::text from statuses where section_id = ? and position = 0", String.class, sectionId));

        assertEquals(1, jdbc.queryForObject(
                "select count(*) from section_audit_log where section_id = ? and action = 'status.created' and field = 'name' and new_value::text = '\"To do\"'",
                Integer.class, sectionId));
    }

    @Test
    void badStatusInputIsRefusedWithTheNameOfTheField() throws Exception {
        createStatus("Open", "#112233");

        assertRefusedOn("name", app.send(HttpMethod.POST, owner, statusesUrl(), status("  ", "#112233")));
        assertRefusedOn("name", app.send(HttpMethod.POST, owner, statusesUrl(), status("x".repeat(41), "#112233")));
        assertRefusedOn("name", app.send(HttpMethod.POST, owner, statusesUrl(), status("OPEN", "#112233")));
        assertRefusedOn("color", app.send(HttpMethod.POST, owner, statusesUrl(), status("Other", "red")));
    }

    @Test
    void aStatusCanBeRenamedAndRecolouredButKeepsItsPlace() throws Exception {
        createStatus("Open", "#112233");
        String second = createStatus("Doing", "#445566");

        ApiResponse updated = app.send(HttpMethod.PUT, owner, statusesUrl() + "/" + second, status("Working", "#AABBCC"));

        assertEquals(200, updated.status());
        assertEquals("Working", updated.body().get("name").asString());
        assertEquals(1, updated.body().get("position").asInt());
        // The same name again is fine for the status itself.
        assertEquals(200, app.send(HttpMethod.PUT, owner, statusesUrl() + "/" + second, status("working", "#AABBCC")).status());
        assertRefusedOn("name", app.send(HttpMethod.PUT, owner, statusesUrl() + "/" + second, status("open", "#AABBCC")));
        assertEquals(404, app.send(HttpMethod.PUT, owner, statusesUrl() + "/" + UUID.randomUUID(), status("A", "#AABBCC")).status());
    }

    @Test
    void reorderingNeedsEveryStatusOnce() throws Exception {
        String first = createStatus("A", "#111111");
        String second = createStatus("B", "#222222");
        String third = createStatus("C", "#333333");

        ApiResponse reordered = app.send(HttpMethod.PUT, owner, statusesUrl() + "/order",
                Map.of("orderedStatusIds", List.of(third, first, second)));

        assertEquals(200, reordered.status());
        assertEquals(List.of("C", "A", "B"), texts(reordered.body(), "name"));
        assertEquals(List.of("C", "A", "B"), statusNames());

        assertEquals(400, app.send(HttpMethod.PUT, owner, statusesUrl() + "/order",
                Map.of("orderedStatusIds", List.of(first, second))).status());
        assertEquals(400, app.send(HttpMethod.PUT, owner, statusesUrl() + "/order",
                Map.of("orderedStatusIds", List.of(first, first, second))).status());
        assertEquals(400, app.send(HttpMethod.PUT, owner, statusesUrl() + "/order",
                Map.of("orderedStatusIds", List.of(first, second, UUID.randomUUID().toString()))).status());
    }

    @Test
    void deletingAStatusClosesTheGapButIsRefusedWhileItHasIssues() throws Exception {
        String first = createStatus("A", "#111111");
        String second = createStatus("B", "#222222");
        createStatus("C", "#333333");

        jdbc.update("""
                insert into issues (workspace_id, section_id, number, title, status_id)
                values (?, ?, 1, 'First issue', ?::uuid)""", workspaceId, sectionId, second);


        ApiResponse refused = app.send(HttpMethod.DELETE, owner, statusesUrl() + "/" + second, null);
        assertEquals(400, refused.status());

        assertEquals(204, app.send(HttpMethod.DELETE, owner, statusesUrl() + "/" + first, null).status());

        assertEquals(List.of("B", "C"), statusNames());
        assertEquals(List.of(0, 1), jdbc.queryForList(
                "select position from statuses where section_id = ? order by position", Integer.class, sectionId));
        assertEquals(404, app.send(HttpMethod.DELETE, owner, statusesUrl() + "/" + first, null).status());
    }

    @Test
    void statusesOfAnotherSectionOrWorkspaceAreNotFound() throws Exception {
        String own = createStatus("A", "#111111");

        TestPerson stranger = app.newPerson("Stella Stranger");
        UUID otherWorkspace = app.createWorkspace(stranger);

        assertEquals(404, app.send(HttpMethod.PUT, stranger, "/api/workspaces/" + otherWorkspace + "/sections/" + sectionId
                + "/statuses/" + own, status("Hijacked", "#111111")).status());
        assertEquals(404, app.send(HttpMethod.POST, stranger, "/api/workspaces/" + workspaceId + "/sections/" + sectionId
                + "/statuses", status("Hijacked", "#111111")).status());
    }

    @Test
    void withoutThePermissionStatusesAndCategoriesCannotBeChanged() throws Exception {
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");

        assertEquals(403, app.send(HttpMethod.POST, member, statusesUrl(), status("Nope", "#111111")).status());
        assertEquals(403, app.send(HttpMethod.POST, member, categoriesUrl(), category("Nope", "#111111", true, false)).status());

        // The workspace permission to edit every section allows configuring them.
        app.grant(workspaceId, "Member", "workspace.sections.edit");
        assertEquals(201, app.send(HttpMethod.POST, member, statusesUrl(), status("Now allowed", "#111111")).status());
        assertEquals(201, app.send(HttpMethod.POST, member, categoriesUrl(), category("Now allowed", "#111111", true, false)).status());
    }

    // ---- categories ------------------------------------------------------

    @Test
    void aCategoryIsCreatedUpdatedAndListedByName() throws Exception {
        ApiResponse created = app.send(HttpMethod.POST, owner, categoriesUrl(),
                Map.of("name", " Bug ", "description", " Something broke ", "color", "#d32f2f", "showOnCards", true, "isArchived", false));

        assertEquals(201, created.status());
        assertEquals("Bug", created.body().get("name").asString());
        assertEquals("Something broke", created.body().get("description").asString());
        assertEquals("#D32F2F", created.body().get("color").asString());
        assertEquals(0, created.body().get("issueCount").asInt());
        String id = created.body().get("id").asString();

        app.send(HttpMethod.POST, owner, categoriesUrl(), category("Alpha", "#111111", false, false));

        ApiResponse updated = app.send(HttpMethod.PUT, owner, categoriesUrl() + "/" + id,
                Map.of("name", "Bug", "description", "", "color", "#D32F2F", "showOnCards", false, "isArchived", true));

        assertEquals(200, updated.status());
        assertEquals(true, updated.body().get("isArchived").asBoolean());
        assertEquals(false, updated.body().get("showOnCards").asBoolean());
        assertEquals(true, updated.body().get("description").isNull());

        assertEquals(List.of("Alpha", "Bug"), texts(app.get(owner, settingsUrl()).body().get("categories"), "name"));
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from section_audit_log where section_id = ? and action = 'category.updated' and field = 'isArchived'",
                Integer.class, sectionId));
    }

    @Test
    void badCategoryInputIsRefusedWithTheNameOfTheField() throws Exception {
        app.send(HttpMethod.POST, owner, categoriesUrl(), category("Bug", "#111111", true, false));

        assertRefusedOn("name", app.send(HttpMethod.POST, owner, categoriesUrl(), category(" ", "#111111", true, false)));
        assertRefusedOn("name", app.send(HttpMethod.POST, owner, categoriesUrl(), category("bug", "#111111", true, false)));
        assertRefusedOn("color", app.send(HttpMethod.POST, owner, categoriesUrl(), category("Other", "#12", true, false)));
        assertRefusedOn("description", app.send(HttpMethod.POST, owner, categoriesUrl(),
                Map.of("name", "Long", "description", "x".repeat(201), "color", "#111111", "showOnCards", true, "isArchived", false)));
    }

    @Test
    void deletingACategoryRemovesItFromTheIssuesThatCarryIt() throws Exception {
        String status = createStatus("Open", "#111111");
        ApiResponse created = app.send(HttpMethod.POST, owner, categoriesUrl(), category("Bug", "#111111", true, false));
        String category = created.body().get("id").asString();

        UUID issueId = jdbc.queryForObject("""
                insert into issues (workspace_id, section_id, number, title, status_id)
                values (?, ?, 1, 'Broken', ?::uuid) returning id""", UUID.class, workspaceId, sectionId, status);
        jdbc.update("insert into issue_categories (workspace_id, issue_id, category_id) values (?, ?, ?::uuid)",
                workspaceId, issueId, category);

        assertEquals(1, app.get(owner, settingsUrl()).body().get("categories").get(0).get("issueCount").asInt());

        assertEquals(204, app.send(HttpMethod.DELETE, owner, categoriesUrl() + "/" + category, null).status());

        assertEquals(0, jdbc.queryForObject("select count(*) from issue_categories where issue_id = ?", Integer.class, issueId));
        assertEquals(1, jdbc.queryForObject("select count(*) from issues where id = ?", Integer.class, issueId));
        assertEquals(404, app.send(HttpMethod.DELETE, owner, categoriesUrl() + "/" + category, null).status());
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from section_audit_log where section_id = ? and action = 'category.deleted'", Integer.class, sectionId));
    }

    @Test
    void twoRequestsCreatingTheSameStatusAtOnceLeaveOne() throws Exception {
        List<ApiResponse> results = TestApp.inParallel(List.of(
                () -> app.send(HttpMethod.POST, owner, statusesUrl(), status("Same", "#111111")),
                () -> app.send(HttpMethod.POST, owner, statusesUrl(), status("same", "#111111"))));

        assertEquals(1, results.stream().filter(result -> result.status() == 201).count());
        assertEquals(1, jdbc.queryForObject("select count(*) from statuses where section_id = ?", Integer.class, sectionId));
    }

    // ---- helpers ---------------------------------------------------------

    private String createStatus(String name, String color) throws Exception {
        ApiResponse created = app.send(HttpMethod.POST, owner, statusesUrl(), status(name, color));
        assertEquals(201, created.status(), String.valueOf(created.body()));

        return created.body().get("id").asString();
    }

    private static Map<String, Object> status(String name, String color) {
        return Map.of("name", name, "color", color);
    }

    private static Map<String, Object> category(String name, String color, boolean showOnCards, boolean archived) {
        return Map.of("name", name, "description", "", "color", color, "showOnCards", showOnCards, "isArchived", archived);
    }

    private List<String> statusNames() {
        return jdbc.queryForList("select name from statuses where section_id = ? order by position", String.class, sectionId);
    }

    private String sectionUrl() {
        return "/api/workspaces/" + workspaceId + "/sections/" + sectionId;
    }

    private String statusesUrl() {
        return sectionUrl() + "/statuses";
    }

    private String categoriesUrl() {
        return sectionUrl() + "/categories";
    }

    private String settingsUrl() {
        return "/api/workspaces/" + workspaceId + "/sections/by-key/PLAT/settings";
    }
}
