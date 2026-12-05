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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

import static me.yavor.issuetracker.utils.accounts.TestApp.assertRefusedOn;
import static me.yavor.issuetracker.utils.accounts.TestApp.texts;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Creating sections, listing them, pinning them and changing their general settings. */
@SpringBootTest
@AutoConfigureMockMvc
class SectionFlowTest {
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
    void aNewSectionStartsWithTheMemberAndAdminRolesAndNoStatuses() throws Exception {
        ApiResponse created = createSection(owner, "  Platform ", "plat");

        assertEquals(201, created.status());
        JsonNode body = created.body();
        assertEquals("Platform", body.get("name").asString());
        assertEquals("PLAT", body.get("key").asString());
        assertEquals("folder", body.get("icon").asString());
        UUID sectionId = UUID.fromString(body.get("id").asString());

        Map<String, Object> member = jdbc.queryForMap(
                "select id, is_system from roles where section_id = ? and name = 'Member'", sectionId);
        assertEquals(true, member.get("is_system"));
        assertEquals(member.get("id").toString(), body.get("defaultRoleId").asString());
        assertEquals(List.of("issue.comment", "issue.create", "issue.move"),
                permissionsOf((UUID) member.get("id")));

        Map<String, Object> admin = jdbc.queryForMap(
                "select id, is_system from roles where section_id = ? and name = 'Admin'", sectionId);
        assertEquals(false, admin.get("is_system"));
        assertEquals(12, permissionsOf((UUID) admin.get("id")).size());
        assertEquals(admin.get("id"), jdbc.queryForObject(
                "select role_id from section_members where section_id = ? and user_id = ?", UUID.class, sectionId,
                owner.id()));

        assertEquals(0, jdbc.queryForObject("select count(*) from statuses where section_id = ?", Integer.class, sectionId));
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from workspace_audit_log where workspace_id = ? and action = 'section.created'",
                Integer.class, workspaceId));
    }

    @Test
    void badInputIsRefusedWithTheNameOfTheField() throws Exception {
        assertRefusedOn("name", createSection(owner, "   ", "AAA"));
        assertRefusedOn("name", createSection(owner, "x".repeat(61), "AAA"));
        assertRefusedOn("key", createSection(owner, "Name", "A"));
        assertRefusedOn("key", createSection(owner, "Name", "ABCDEF"));
        assertRefusedOn("key", createSection(owner, "Name", "A1B"));
        assertRefusedOn("icon", send(HttpMethod.POST, owner, sectionsUrl(),
                Map.of("name", "Name", "key", "NAM", "icon", "rocket", "description", "")));
        assertRefusedOn("description", send(HttpMethod.POST, owner, sectionsUrl(),
                Map.of("name", "Name", "key", "NAM", "icon", "folder", "description", "d".repeat(281))));
    }

    @Test
    void aKeyIsUniqueInTheWorkspaceAndAnOldKeyStaysReserved() throws Exception {
        UUID first = idOf(createSection(owner, "First", "ONE"));

        assertRefusedOn("key", createSection(owner, "Second", "one"));

        assertEquals(200, update(owner, first, "First", "UNO", "folder", "").status());

        assertRefusedOn("key", createSection(owner, "Second", "ONE"));
        assertEquals(201, createSection(owner, "Second", "TWO").status());
    }

    @Test
    void creatingNeedsThePermissionAndMembershipOfTheWorkspace() throws Exception {
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");
        TestPerson stranger = app.newPerson("Sam Stranger");

        assertEquals(403, createSection(member, "Nope", "NOP").status());
        assertEquals(404, createSection(stranger, "Nope", "NOP").status());

        app.grant(workspaceId, "Member", "workspace.sections.create");

        assertEquals(201, createSection(member, "Mine", "MIN").status());
    }

    @Test
    void aSectionIsSeenByWhoeverCanSeeAllSectionsAndByItsMembers() throws Exception {
        createSection(owner, "Platform", "PLAT");
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");

        JsonNode asMember = app.get(member, sectionsUrl()).body();
        assertEquals(List.of("PLAT"), texts(asMember, "key"));
        assertEquals("Member", asMember.get(0).get("roleName").asString());
        assertEquals("Admin", app.get(owner, sectionsUrl()).body().get(0).get("roleName").asString());

        // Without "View all sections" a person only sees the sections where their role allows it.
        jdbc.update("""
                delete from role_permissions where role_id = ? and permission_id =
                (select id from permissions where key = 'workspace.sections.view')""",
                app.roleId(workspaceId, "Member"));

        assertEquals(List.of(), texts(app.get(member, sectionsUrl()).body(), "key"));
        UUID sectionId = sectionId("PLAT");
        assertEquals(404, send(HttpMethod.PUT, member, pinUrl(sectionId), null).status());

        jdbc.update("""
                insert into section_members (workspace_id, section_id, user_id, role_id)
                values (?, ?, ?, (select default_role_id from sections where id = ?))""",
                workspaceId, sectionId, member.id(), sectionId);

        assertEquals(List.of("PLAT"), texts(app.get(member, sectionsUrl()).body(), "key"));

        // Any role in the section is enough to see it, even one without a single permission.
        UUID emptyRoleId = UUID.fromString(send(HttpMethod.POST, owner, sectionsUrl() + "/" + sectionId + "/roles",
                Map.of("name", "Observer", "description", "", "permissionKeys", List.of())).body().get("id").asString());
        jdbc.update("update section_members set role_id = ? where section_id = ? and user_id = ?",
                emptyRoleId, sectionId, member.id());

        assertEquals(List.of("PLAT"), texts(app.get(member, sectionsUrl()).body(), "key"));
        assertEquals(200, app.get(member, sectionsUrl() + "/by-key/PLAT/board").status());
        // Seeing the section does not allow anything else.
        assertEquals(403, app.get(member, sectionsUrl() + "/by-key/PLAT/settings").status());
    }

    @Test
    void pinningIsPrivateAndDoingItTwiceChangesNothing() throws Exception {
        UUID sectionId = idOf(createSection(owner, "Platform", "PLAT"));
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");

        assertEquals(204, send(HttpMethod.PUT, owner, pinUrl(sectionId), null).status());
        assertEquals(204, send(HttpMethod.PUT, owner, pinUrl(sectionId), null).status());

        assertEquals(true, app.get(owner, sectionsUrl()).body().get(0).get("pinned").asBoolean());
        assertEquals(false, app.get(member, sectionsUrl()).body().get(0).get("pinned").asBoolean());

        assertEquals(204, send(HttpMethod.DELETE, owner, pinUrl(sectionId), null).status());
        assertEquals(204, send(HttpMethod.DELETE, owner, pinUrl(sectionId), null).status());
        assertEquals(false, app.get(owner, sectionsUrl()).body().get(0).get("pinned").asBoolean());
    }

    @Test
    void theSettingsComeWithRolesCatalogAndThePermissionsOfTheCaller() throws Exception {
        createSection(owner, "Platform", "PLAT");

        ApiResponse settings = app.get(owner, sectionsUrl() + "/by-key/plat/settings");

        assertEquals(200, settings.status());
        JsonNode body = settings.body();
        assertEquals("PLAT", body.get("section").get("key").asString());
        assertEquals(List.of("Member", "Admin"), texts(body.get("roles"), "name"));
        assertEquals(1, body.get("roles").get(1).get("memberCount").asInt());
        assertEquals(12, body.get("permissionCatalog").size());
        assertEquals(12, body.get("permissions").size());
        assertEquals(0, body.get("categories").size());
        assertFalse(body.has("workspaceGrantsSectionView"));
    }

    @Test
    void theSettingsNeedThePermissionAndAnOldKeyStillFindsTheSection() throws Exception {
        UUID sectionId = idOf(createSection(owner, "Platform", "PLAT"));
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");

        assertEquals(403, app.get(member, sectionsUrl() + "/by-key/PLAT/settings").status());
        assertEquals(404, app.get(member, sectionsUrl() + "/by-key/NOPE/settings").status());

        assertEquals(200, update(owner, sectionId, "Platform", "PLT", "folder", "").status());

        ApiResponse byOldKey = app.get(owner, sectionsUrl() + "/by-key/PLAT/settings");
        assertEquals(200, byOldKey.status());
        assertEquals("PLT", byOldKey.body().get("section").get("key").asString());
    }

    @Test
    void whoCanConfigureEverySectionMayChangeSettingsButNotWorkOnIssues() throws Exception {
        UUID sectionId = idOf(createSection(owner, "Platform", "PLAT"));
        TestPerson admin = app.newPerson("Alex Admin");
        app.addMember(workspaceId, admin, "Member", "ACTIVE");

        assertEquals(403, update(admin, sectionId, "Renamed", "PLAT", "folder", "").status());

        app.grant(workspaceId, "Member", "workspace.sections.edit");

        assertEquals(200, update(admin, sectionId, "Renamed", "PLAT", "folder", "").status());
        JsonNode permissions = app.get(admin, sectionsUrl() + "/by-key/PLAT/settings").body().get("permissions");
        assertTrue(texts(permissions, null).contains("section.settings.edit"));
        assertEquals(false, texts(permissions, null).contains("issue.edit"));
    }

    @Test
    void changingTheSettingsRecordsEachChangedFieldAndKeepsTheOldKey() throws Exception {
        UUID sectionId = idOf(createSection(owner, "Platform", "PLAT"));

        ApiResponse updated = update(owner, sectionId, " Core ", "core", "code", "  Notes ");

        assertEquals(200, updated.status());
        assertEquals("Core", updated.body().get("name").asString());
        assertEquals("CORE", updated.body().get("key").asString());
        assertEquals("code", updated.body().get("icon").asString());
        assertEquals("Notes", updated.body().get("description").asString());

        List<Map<String, Object>> audit = jdbc.queryForList("""
                select field, old_value::text as old_value, new_value::text as new_value
                from section_audit_log where section_id = ? and action = 'section.updated' order by id""", sectionId);
        assertEquals(List.of("name", "key", "icon", "description"), audit.stream().map(row -> row.get("field")).toList());
        assertEquals("\"PLAT\"", audit.get(1).get("old_value"));
        assertEquals("\"CORE\"", audit.get(1).get("new_value"));
        assertEquals(sectionId, jdbc.queryForObject(
                "select section_id from section_key_history where workspace_id = ? and old_key = 'PLAT'", UUID.class,
                workspaceId));

        // Nothing changed: nothing is recorded.
        update(owner, sectionId, "Core", "CORE", "code", "Notes");
        assertEquals(4, jdbc.queryForObject("select count(*) from section_audit_log where section_id = ?",
                Integer.class, sectionId));
    }

    @Test
    void takingAnOldKeyBackFreesItFromTheHistory() throws Exception {
        UUID sectionId = idOf(createSection(owner, "Platform", "PLAT"));

        update(owner, sectionId, "Platform", "CORE", "folder", "");
        update(owner, sectionId, "Platform", "PLAT", "folder", "");

        assertEquals(0, jdbc.queryForObject(
                "select count(*) from section_key_history where workspace_id = ? and old_key = 'PLAT'", Integer.class,
                workspaceId));
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from section_key_history where workspace_id = ? and old_key = 'CORE'", Integer.class,
                workspaceId));
    }

    @Test
    void aSectionOfAnotherWorkspaceIsNotFound() throws Exception {
        UUID sectionId = idOf(createSection(owner, "Platform", "PLAT"));
        TestPerson other = app.newPerson("Olga Other");
        UUID otherWorkspace = app.createWorkspace(other);

        assertEquals(404, send(HttpMethod.PATCH, other, "/api/workspaces/" + otherWorkspace + "/sections/" + sectionId,
                Map.of("name", "X", "key", "XX", "icon", "folder", "description", "")).status());
        assertEquals(404, send(HttpMethod.PUT, other, "/api/workspaces/" + otherWorkspace + "/sections/" + sectionId
                + "/pin", null).status());
        assertEquals(List.of(), texts(app.get(other, "/api/workspaces/" + otherWorkspace + "/sections").body(), "key"));
    }

    @Test
    void twoSectionsCreatedWithOneKeyAtTheSameTimeEndInOneSection() throws Exception {
        List<Callable<ApiResponse>> requests = List.of(
                () -> createSection(owner, "One", "SAME"),
                () -> createSection(owner, "Two", "SAME"));

        List<Integer> statuses = TestApp.inParallel(requests).stream().map(ApiResponse::status).sorted().toList();

        assertEquals(List.of(201, 400), statuses);
    }

    // ---- helpers ---------------------------------------------------------

    private String sectionsUrl() {
        return "/api/workspaces/" + workspaceId + "/sections";
    }

    private String pinUrl(UUID sectionId) {
        return sectionsUrl() + "/" + sectionId + "/pin";
    }

    private ApiResponse send(HttpMethod method, TestPerson person, String url, Object body) throws Exception {
        return app.send(method, person, url, body);
    }

    private ApiResponse createSection(TestPerson person, String name, String key) throws Exception {
        return send(HttpMethod.POST, person, sectionsUrl(),
                Map.of("name", name, "key", key, "icon", "folder", "description", ""));
    }

    private ApiResponse update(TestPerson person, UUID sectionId, String name, String key, String icon,
                               String description) throws Exception {
        return send(HttpMethod.PATCH, person, sectionsUrl() + "/" + sectionId,
                Map.of("name", name, "key", key, "icon", icon, "description", description));
    }

    private static UUID idOf(ApiResponse created) {
        assertEquals(201, created.status());

        return UUID.fromString(created.body().get("id").asString());
    }

    private UUID sectionId(String key) {
        return jdbc.queryForObject("select id from sections where workspace_id = ? and key = ?", UUID.class,
                workspaceId, key);
    }

    private List<String> permissionsOf(UUID roleId) {
        return jdbc.queryForList("""
                select p.key from role_permissions rp join permissions p on p.id = rp.permission_id
                where rp.role_id = ? order by p.key""", String.class, roleId);
    }
}
