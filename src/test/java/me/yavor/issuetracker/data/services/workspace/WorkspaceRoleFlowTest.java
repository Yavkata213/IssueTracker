package me.yavor.issuetracker.data.services.workspace;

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

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static me.yavor.issuetracker.utils.accounts.TestApp.assertRefusedOn;
import static me.yavor.issuetracker.utils.accounts.TestApp.texts;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Creating, changing and deleting workspace roles. */
@SpringBootTest
@AutoConfigureMockMvc
class WorkspaceRoleFlowTest {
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

    @BeforeEach
    void setUp() throws Exception {
        app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        owner = app.newPerson("Olivia Owner");
        workspaceId = app.createWorkspace(owner);
    }

    @Test
    void aNewRoleGrantsItsPermissionsAndWhatTheyImply() throws Exception {
        ApiResponse created = app.send(HttpMethod.POST, owner, rolesUrl(),
                roleWithDescription("  Helpdesk ", "  Answers questions  ", "workspace.members.invite", "workspace.sections.audit.view"));

        assertEquals(201, created.status());
        JsonNode body = created.body();
        assertEquals("Helpdesk", body.get("name").asString());
        assertEquals("Answers questions", body.get("description").asString());
        assertEquals(false, body.get("isSystem").asBoolean());
        assertEquals("WORKSPACE", body.get("scope").asString());
        assertEquals(0, body.get("memberCount").asInt());
        // "View users" and "View all sections" come with the permissions that need them.
        assertEquals(List.of("workspace.members.invite", "workspace.members.view", "workspace.sections.audit.view",
                "workspace.sections.view"), texts(body.get("permissionKeys"), null));

        Map<String, Object> audit = jdbc.queryForMap("""
                select actor_id, target_type, target_id, details::text as details from workspace_audit_log
                where workspace_id = ? and action = 'role.created'""", workspaceId);
        assertEquals(owner.id(), audit.get("actor_id"));
        assertEquals("ROLE", audit.get("target_type"));
        assertEquals(body.get("id").asString(), audit.get("target_id").toString());
        assertEquals("Helpdesk", json.readTree((String) audit.get("details")).get("name").asString());
    }

    @Test
    void badRoleInputIsRefusedWithTheNameOfTheField() throws Exception {
        assertRefusedOn("name", app.send(HttpMethod.POST, owner, rolesUrl(), role("  ")));
        assertRefusedOn("name", app.send(HttpMethod.POST, owner, rolesUrl(), role("x".repeat(41))));
        assertRefusedOn("description", app.send(HttpMethod.POST, owner, rolesUrl(),
                Map.of("name", "Fine", "description", "d".repeat(201), "permissionKeys", List.of())));
        assertRefusedOn("permissionKeys", app.send(HttpMethod.POST, owner, rolesUrl(), role("Fine", "no.such.key")));
        // A section permission cannot be given by a workspace role.
        assertRefusedOn("permissionKeys", app.send(HttpMethod.POST, owner, rolesUrl(), role("Fine", "issue.edit")));

        app.send(HttpMethod.POST, owner, rolesUrl(), role("Helpdesk")).status();
        assertRefusedOn("name", app.send(HttpMethod.POST, owner, rolesUrl(), role("hELPdesk")));
        assertRefusedOn("name", app.send(HttpMethod.POST, owner, rolesUrl(), role("Owner")));
        assertEquals(3, roleCount());
    }

    @Test
    void theSameNameIsFineInAnotherWorkspace() throws Exception {
        UUID other = app.createWorkspace(owner);

        assertEquals(201, app.send(HttpMethod.POST, owner, rolesUrl(), role("Helpdesk")).status());
        assertEquals(201, app.send(HttpMethod.POST, owner, "/api/workspaces/" + other + "/roles", role("Helpdesk")).status());
    }

    @Test
    void editingAReplacesNameDescriptionAndPermissionsAndIsAudited() throws Exception {
        UUID roleId = createRole("Helpdesk", "workspace.members.invite");

        ApiResponse updated = app.send(HttpMethod.PUT, owner, rolesUrl() + "/" + roleId,
                role("Support", "workspace.settings.edit"));

        assertEquals(200, updated.status());
        assertEquals("Support", updated.body().get("name").asString());
        assertEquals(List.of("workspace.settings.edit"), texts(updated.body().get("permissionKeys"), null));

        JsonNode details = json.readTree(jdbc.queryForObject("""
                select details::text from workspace_audit_log where workspace_id = ? and action = 'role.updated'""",
                String.class, workspaceId));
        assertEquals("Helpdesk", details.get("name").get("from").asString());
        assertEquals("Support", details.get("name").get("to").asString());
        assertEquals(List.of("workspace.settings.edit"), texts(details.get("permissionsAdded"), null));
        assertEquals(List.of("workspace.members.invite", "workspace.members.view"),
                texts(details.get("permissionsRemoved"), null));
    }

    @Test
    void aRoleKeepsItsOwnNameWhenSavedAgainAndCannotTakeAnotherRolesName() throws Exception {
        UUID helpdesk = createRole("Helpdesk");
        createRole("Support");

        assertEquals(200, app.send(HttpMethod.PUT, owner, rolesUrl() + "/" + helpdesk, role("HELPDESK")).status());
        assertRefusedOn("name", app.send(HttpMethod.PUT, owner, rolesUrl() + "/" + helpdesk, role("support")));
    }

    @Test
    void theOwnerRoleCannotBeChangedOrDeleted() throws Exception {
        UUID ownerRole = app.roleId(workspaceId, "Owner");

        ApiResponse change = app.send(HttpMethod.PUT, owner, rolesUrl() + "/" + ownerRole, role("Boss"));
        assertEquals(403, change.status());
        assertEquals("FORBIDDEN", change.code());
        assertEquals(403, app.send(HttpMethod.DELETE, owner, rolesUrl() + "/" + ownerRole, null).status());
        assertEquals("Owner", jdbc.queryForObject("select name from roles where id = ?", String.class, ownerRole));
    }

    @Test
    void aRoleOfAnotherWorkspaceIsNotFound() throws Exception {
        TestPerson otherOwner = app.newPerson("Otto Other");
        UUID otherWorkspace = app.createWorkspace(otherOwner);
        UUID foreignRole = app.roleId(otherWorkspace, "Member");

        assertEquals(404, app.send(HttpMethod.PUT, owner, rolesUrl() + "/" + foreignRole, role("Mine")).status());
        assertEquals(404, app.send(HttpMethod.DELETE, owner, rolesUrl() + "/" + foreignRole, null).status());
        assertEquals(404, app.send(HttpMethod.PUT, owner, rolesUrl() + "/" + UUID.randomUUID(), role("Mine")).status());
        assertEquals("Member", jdbc.queryForObject("select name from roles where id = ?", String.class, foreignRole));
    }

    @Test
    void aRoleCanBeDeletedUnlessItIsTheDefaultOrHasMembers() throws Exception {
        UUID free = createRole("Free", "workspace.members.view");
        UUID busy = createRole("Busy");
        app.addPlainMember(workspaceId, "Busy Person", "Busy", "ACTIVE");

        assertEquals(400, app.send(HttpMethod.DELETE, owner, rolesUrl() + "/" + busy, null).status());
        assertEquals(400, app.send(HttpMethod.DELETE, owner, rolesUrl() + "/" + app.roleId(workspaceId, "Member"), null).status());
        assertEquals(1, roleExists(busy));

        assertEquals(204, app.send(HttpMethod.DELETE, owner, rolesUrl() + "/" + free, null).status());
        assertEquals(0, roleExists(free));
        assertEquals(0, jdbc.queryForObject("select count(*) from role_permissions where role_id = ?", Long.class, free));
        assertEquals(1, jdbc.queryForObject("""
                select count(*) from workspace_audit_log where workspace_id = ? and action = 'role.deleted'""",
                Long.class, workspaceId));
    }

    @Test
    void peopleWithoutTheRolesPermissionAreRefused() throws Exception {
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");
        TestPerson stranger = app.newPerson("Sam Stranger");
        UUID roleId = createRole("Helpdesk");

        for (TestPerson person : List.of(member, stranger)) {
            int expected = person == member
                    ? 403
                    : 404;
            assertEquals(expected, app.send(HttpMethod.POST, person, rolesUrl(), role("Another")).status());
            assertEquals(expected, app.send(HttpMethod.PUT, person, rolesUrl() + "/" + roleId, role("Another")).status());
            assertEquals(expected, app.send(HttpMethod.DELETE, person, rolesUrl() + "/" + roleId, null).status());
        }

        assertEquals(401, app.send(HttpMethod.POST, null, rolesUrl(), role("Another")).status());
        assertEquals(3, roleCount());
    }

    @Test
    void twoRolesWithTheSameNameCreatedAtOnceEndWithOne() throws Exception {
        List<ApiResponse> results = TestApp.inParallel(List.of(
                () -> app.send(HttpMethod.POST, owner, rolesUrl(), role("Twin")),
                () -> app.send(HttpMethod.POST, owner, rolesUrl(), role("twin"))));

        assertEquals(1, results.stream().filter(result -> result.status() == 201).count());
        assertEquals(1, results.stream().filter(result -> result.status() == 400).count());
        assertEquals(1, jdbc.queryForObject("""
                select count(*) from roles where workspace_id = ? and lower(name) = 'twin'""", Long.class, workspaceId));
    }

    // ---- helpers --------------------------------------------------------

    private String rolesUrl() {
        return "/api/workspaces/" + workspaceId + "/roles";
    }

    private static Map<String, Object> role(String name, String... permissionKeys) {
        return Map.of("name", name, "description", "", "permissionKeys", List.of(permissionKeys));
    }

    private static Map<String, Object> roleWithDescription(String name, String description, String... permissionKeys) {
        return Map.of("name", name, "description", description, "permissionKeys", List.of(permissionKeys));
    }

    private UUID createRole(String name, String... permissionKeys) throws Exception {
        ApiResponse created = app.send(HttpMethod.POST, owner, rolesUrl(), role(name, permissionKeys));
        assertEquals(201, created.status());

        return UUID.fromString(created.body().get("id").asString());
    }

    private long roleCount() {
        return jdbc.queryForObject("select count(*) from roles where workspace_id = ?", Long.class, workspaceId);
    }

    private long roleExists(UUID roleId) {
        return jdbc.queryForObject("select count(*) from roles where id = ?", Long.class, roleId);
    }
}
