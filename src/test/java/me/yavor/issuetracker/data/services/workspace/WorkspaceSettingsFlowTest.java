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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static me.yavor.issuetracker.utils.accounts.TestApp.assertRefusedOn;
import static me.yavor.issuetracker.utils.accounts.TestApp.texts;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The workspace settings: what the page reads and the General tab's changes. */
@SpringBootTest
@AutoConfigureMockMvc
class WorkspaceSettingsFlowTest {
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

    @BeforeEach
    void setUp() {
        app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
    }

    @Test
    void theOwnerReadsEverythingTheSettingsPagesNeed() throws Exception {
        TestPerson owner = app.newPerson("Olivia Owner");
        UUID workspaceId = app.createWorkspace(owner);

        ApiResponse response = app.get(owner, "/api/workspaces/" + workspaceId + "/settings");
        assertEquals(200, response.status());

        JsonNode settings = response.body();
        assertEquals(workspaceId.toString(), settings.get("workspace").get("id").asString());
        assertEquals(14, settings.get("permissions").size());
        assertEquals(0, settings.get("sections").size());

        JsonNode roles = settings.get("roles");
        assertEquals(List.of("Owner", "Member"), texts(roles, "name"));
        assertTrue(roles.get(0).get("isSystem").asBoolean());
        assertEquals("WORKSPACE", roles.get(0).get("scope").asString());
        assertTrue(roles.get(0).get("sectionId").isNull());
        assertEquals(1, roles.get(0).get("memberCount").asInt());
        assertEquals(14, roles.get(0).get("permissionKeys").size());
        assertEquals(List.of("workspace.sections.view"), texts(roles.get(1).get("permissionKeys"), null));

        JsonNode catalog = settings.get("permissionCatalog");
        assertEquals(14, catalog.size());
        assertEquals("workspace.sections.view", catalog.get(0).get("key").asString());
        assertEquals("Sections", catalog.get(0).get("category").asString());
        assertEquals("WORKSPACE", catalog.get(0).get("scope").asString());
    }

    @Test
    void onlyPeopleWithTheSettingsPermissionCanReadOrChange() throws Exception {
        TestPerson owner = app.newPerson("Olivia Owner");
        UUID workspaceId = app.createWorkspace(owner);
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");
        TestPerson stranger = app.newPerson("Sam Stranger");

        Map<String, Object> change = general("Renamed", "renamed-" + shortId(), app.roleId(workspaceId, "Member"));

        assertEquals(403, app.get(member, settingsUrl(workspaceId)).status());
        assertEquals(403, app.send(HttpMethod.PATCH, member, workspaceUrl(workspaceId), change).status());
        assertEquals(404, app.get(stranger, settingsUrl(workspaceId)).status());
        assertEquals(404, app.send(HttpMethod.PATCH, stranger, workspaceUrl(workspaceId), change).status());
        assertEquals(401, app.send(HttpMethod.PATCH, null, workspaceUrl(workspaceId), change).status());
        assertEquals("Test workspace", jdbc.queryForObject("select name from workspaces where id = ?", String.class, workspaceId));
    }

    @Test
    void theGeneralTabChangesNameUrlAndDefaultRoleAndIsAudited() throws Exception {
        TestPerson owner = app.newPerson("Olivia Owner");
        UUID workspaceId = app.createWorkspace(owner);
        UUID viewer = createRole(owner, workspaceId, "Viewer");
        String slug = "acme-" + shortId();

        ApiResponse updated = app.send(HttpMethod.PATCH, owner, workspaceUrl(workspaceId), general("  Acme Studio ", slug, viewer));

        assertEquals(200, updated.status());
        assertEquals("Acme Studio", updated.body().get("name").asString());
        assertEquals(slug, updated.body().get("slug").asString());
        assertEquals(viewer.toString(), updated.body().get("defaultRoleId").asString());
        assertEquals(slug, jdbc.queryForObject("select slug from workspaces where id = ?", String.class, workspaceId));

        Map<String, Object> audit = jdbc.queryForMap("""
                select actor_id, target_type, target_id, details::text as details from workspace_audit_log
                where workspace_id = ? and action = 'workspace.updated'""", workspaceId);
        assertEquals(owner.id(), audit.get("actor_id"));
        assertEquals("WORKSPACE", audit.get("target_type"));
        assertEquals(workspaceId, audit.get("target_id"));

        JsonNode details = json.readTree((String) audit.get("details"));
        assertEquals("Test workspace", details.get("name").get("from").asString());
        assertEquals("Acme Studio", details.get("name").get("to").asString());
        assertEquals("Member", details.get("defaultRole").get("from").asString());
        assertEquals("Viewer", details.get("defaultRole").get("to").asString());
    }

    @Test
    void savingWithoutAChangeWritesNoAuditEntry() throws Exception {
        TestPerson owner = app.newPerson("Olivia Owner");
        UUID workspaceId = app.createWorkspace(owner);
        String slug = jdbc.queryForObject("select slug from workspaces where id = ?", String.class, workspaceId);

        ApiResponse same = app.send(HttpMethod.PATCH, owner, workspaceUrl(workspaceId),
                general("Test workspace", slug, app.roleId(workspaceId, "Member")));

        assertEquals(200, same.status());
        assertEquals(0, auditCount(workspaceId, "workspace.updated"));
    }

    @Test
    void removingTheLogoClearsItAndIsAudited() throws Exception {
        TestPerson owner = app.newPerson("Olivia Owner");
        UUID workspaceId = app.createWorkspace(owner);
        jdbc.update("insert into workspace_logos (workspace_id, content_type, content) values (?, 'image/png', ?)",
                workspaceId, new byte[]{1, 2, 3});
        jdbc.update("update workspaces set logo_updated_at = now() at time zone 'utc' where id = ?", workspaceId);
        String slug = jdbc.queryForObject("select slug from workspaces where id = ?", String.class, workspaceId);

        Map<String, Object> body = new HashMap<>(general("Test workspace", slug, app.roleId(workspaceId, "Member")));
        body.put("removeLogo", true);
        ApiResponse updated = app.send(HttpMethod.PATCH, owner, workspaceUrl(workspaceId), body);

        assertEquals(200, updated.status());
        assertTrue(updated.body().get("logoUrl").isNull());
        assertEquals(0, jdbc.queryForObject("select count(*) from workspace_logos where workspace_id = ?", Integer.class,
                workspaceId));
        assertEquals(1, auditCount(workspaceId, "workspace.updated"));
    }

    @Test
    void badValuesAreRefusedWithTheNameOfTheField() throws Exception {
        TestPerson owner = app.newPerson("Olivia Owner");
        UUID workspaceId = app.createWorkspace(owner);
        UUID member = app.roleId(workspaceId, "Member");
        String url = workspaceUrl(workspaceId);

        assertRefusedOn("name", app.send(HttpMethod.PATCH, owner, url, general("   ", "fine-slug", member)));
        assertRefusedOn("name", app.send(HttpMethod.PATCH, owner, url, general("x".repeat(61), "fine-slug", member)));
        assertRefusedOn("slug", app.send(HttpMethod.PATCH, owner, url, general("Name", "Not Valid", member)));
        assertRefusedOn("slug", app.send(HttpMethod.PATCH, owner, url, general("Name", "ab", member)));
        assertRefusedOn("slug", app.send(HttpMethod.PATCH, owner, url, general("Name", "admin", member)));
        assertRefusedOn("defaultRoleId", app.send(HttpMethod.PATCH, owner, url, general("Name", "fine-slug", UUID.randomUUID())));
        assertRefusedOn("defaultRoleId", app.send(HttpMethod.PATCH, owner, url,
                general("Name", "fine-slug", app.roleId(workspaceId, "Owner"))));
        assertEquals(400, app.send(HttpMethod.PATCH, owner, url, Map.of("name", "Name")).status());
        assertEquals("Test workspace", jdbc.queryForObject("select name from workspaces where id = ?", String.class, workspaceId));
    }

    @Test
    void aRoleOfAnotherWorkspaceCannotBeTheDefault() throws Exception {
        TestPerson owner = app.newPerson("Olivia Owner");
        UUID workspaceId = app.createWorkspace(owner);
        UUID otherWorkspace = app.createWorkspace(owner);

        assertRefusedOn("defaultRoleId", app.send(HttpMethod.PATCH, owner, workspaceUrl(workspaceId),
                general("Name", "fine-" + shortId(), app.roleId(otherWorkspace, "Member"))));
    }

    @Test
    void aUrlUsedByAnotherWorkspaceIsRefused() throws Exception {
        TestPerson owner = app.newPerson("Olivia Owner");
        UUID workspaceId = app.createWorkspace(owner);
        UUID otherWorkspace = app.createWorkspace(owner);
        String taken = jdbc.queryForObject("select slug from workspaces where id = ?", String.class, otherWorkspace);

        assertRefusedOn("slug", app.send(HttpMethod.PATCH, owner, workspaceUrl(workspaceId),
                general("Name", taken, app.roleId(workspaceId, "Member"))));
    }

    @Test
    void twoWorkspacesTakingTheSameUrlAtOnceEndWithOneWinner() throws Exception {
        TestPerson first = app.newPerson("First Owner");
        TestPerson second = app.newPerson("Second Owner");
        UUID firstWorkspace = app.createWorkspace(first);
        UUID secondWorkspace = app.createWorkspace(second);
        String slug = "race-" + shortId();

        List<ApiResponse> results = TestApp.inParallel(List.of(
                () -> app.send(HttpMethod.PATCH, first, workspaceUrl(firstWorkspace),
                        general("A", slug, app.roleId(firstWorkspace, "Member"))),
                () -> app.send(HttpMethod.PATCH, second, workspaceUrl(secondWorkspace),
                        general("B", slug, app.roleId(secondWorkspace, "Member")))));

        assertEquals(1, results.stream().filter(result -> result.status() == 200).count());
        assertTrue(results.stream().filter(result -> result.status() != 200).allMatch(result -> Set.of(400, 409).contains(result.status())));
        assertEquals(1, jdbc.queryForObject("select count(*) from workspaces where slug = ?", Long.class, slug));
    }

    // ---- helpers --------------------------------------------------------

    private static String settingsUrl(UUID workspaceId) {
        return workspaceUrl(workspaceId) + "/settings";
    }

    private static String workspaceUrl(UUID workspaceId) {
        return "/api/workspaces/" + workspaceId;
    }

    private static Map<String, Object> general(String name, String slug, UUID defaultRoleId) {
        return Map.of("name", name, "slug", slug, "defaultRoleId", defaultRoleId.toString(), "removeLogo", false);
    }

    private static String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private UUID createRole(TestPerson person, UUID workspaceId, String name) throws Exception {
        ApiResponse created = app.send(HttpMethod.POST, person, workspaceUrl(workspaceId) + "/roles",
                Map.of("name", name, "description", "", "permissionKeys", List.of("workspace.sections.view")));
        assertEquals(201, created.status());

        return UUID.fromString(created.body().get("id").asString());
    }

    private long auditCount(UUID workspaceId, String action) {
        return jdbc.queryForObject("select count(*) from workspace_audit_log where workspace_id = ? and action = ?",
                Long.class, workspaceId, action);
    }

}
