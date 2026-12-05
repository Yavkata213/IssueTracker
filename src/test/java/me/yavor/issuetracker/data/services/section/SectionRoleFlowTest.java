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

import static me.yavor.issuetracker.utils.accounts.TestApp.assertRefusedOn;
import static me.yavor.issuetracker.utils.accounts.TestApp.texts;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The roles of a section and the people who hold them. */
@SpringBootTest
@AutoConfigureMockMvc
class SectionRoleFlowTest {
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
    private UUID memberRoleId;
    private UUID adminRoleId;

    @BeforeEach
    void setUp() throws Exception {
        app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        owner = app.newPerson("Olivia Owner");
        workspaceId = app.createWorkspace(owner);

        ApiResponse created = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Platform", "key", "PLAT", "icon", "folder", "description", ""));
        assertEquals(201, created.status());
        sectionId = UUID.fromString(created.body().get("id").asString());
        memberRoleId = UUID.fromString(created.body().get("defaultRoleId").asString());
        adminRoleId = jdbc.queryForObject("select id from roles where section_id = ? and name = 'Admin'", UUID.class,
                sectionId);
    }

    @Test
    void aNewRoleGrantsExactlyItsPermissions() throws Exception {
        ApiResponse created = app.send(HttpMethod.POST, owner, rolesUrl(),
                roleWithDescription("  Triager ", "  Sorts issues ", "issue.edit"));

        assertEquals(201, created.status());
        JsonNode body = created.body();
        assertEquals("Triager", body.get("name").asString());
        assertEquals("Sorts issues", body.get("description").asString());
        assertEquals("SECTION", body.get("scope").asString());
        assertEquals(sectionId.toString(), body.get("sectionId").asString());
        assertEquals(false, body.get("isSystem").asBoolean());
        assertEquals(List.of("issue.edit"), texts(body.get("permissionKeys"), null));

        Map<String, Object> audit = jdbc.queryForMap("""
                select actor_id, entity_type, field, new_value::text as new_value from section_audit_log
                where section_id = ? and action = 'role.created'""", sectionId);
        assertEquals(owner.id(), audit.get("actor_id"));
        assertEquals("ROLE", audit.get("entity_type"));
        assertEquals("\"Triager\"", audit.get("new_value"));
    }

    @Test
    void aRoleWithoutPermissionsIsAllowedAndKeepsNoneOfThem() throws Exception {
        ApiResponse created = app.send(HttpMethod.POST, owner, rolesUrl(), role("Empty"));

        assertEquals(201, created.status());
        assertEquals(List.of(), texts(created.body().get("permissionKeys"), null));
    }

    @Test
    void badRoleInputIsRefusedWithTheNameOfTheField() throws Exception {
        assertRefusedOn("name", app.send(HttpMethod.POST, owner, rolesUrl(), role("  ")));
        assertRefusedOn("name", app.send(HttpMethod.POST, owner, rolesUrl(), role("x".repeat(41))));
        assertRefusedOn("name", app.send(HttpMethod.POST, owner, rolesUrl(), role("admin")));
        assertRefusedOn("permissionKeys", app.send(HttpMethod.POST, owner, rolesUrl(), role("Odd", "nope")));
        // A workspace permission is not a section permission.
        assertRefusedOn("permissionKeys",
                app.send(HttpMethod.POST, owner, rolesUrl(), role("Odd", "workspace.members.view")));
    }

    @Test
    void aRoleOfAnotherSectionHasNoEffectHere() throws Exception {
        ApiResponse other = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Other", "key", "OTH", "icon", "folder", "description", ""));
        UUID otherRoleId = UUID.fromString(other.body().get("defaultRoleId").asString());

        // The same name is fine in another section.
        assertEquals(201, app.send(HttpMethod.POST, owner, rolesUrl(), role("Helper")).status());
        assertEquals(404, app.send(HttpMethod.PUT, owner, rolesUrl() + "/" + otherRoleId, role("Hijack")).status());
        assertEquals(404, app.send(HttpMethod.DELETE, owner, rolesUrl() + "/" + otherRoleId, null).status());
        assertEquals(404, app.get(owner, rolesUrl() + "/" + otherRoleId + "/members").status());
    }

    @Test
    void changingARoleReplacesItsPermissionsAndRecordsWhatChanged() throws Exception {
        UUID roleId = UUID.fromString(
                app.send(HttpMethod.POST, owner, rolesUrl(), role("Triager", "issue.edit")).body().get("id").asString());

        ApiResponse updated = app.send(HttpMethod.PUT, owner, rolesUrl() + "/" + roleId,
                role("Sorter", "issue.comment"));

        assertEquals(200, updated.status());
        assertEquals("Sorter", updated.body().get("name").asString());
        assertEquals(List.of("issue.comment"), texts(updated.body().get("permissionKeys"), null));

        List<Map<String, Object>> audit = jdbc.queryForList("""
                select field, new_value::text as new_value from section_audit_log
                where section_id = ? and action = 'role.updated' order by id""", sectionId);
        assertEquals(List.of("name", "permissionsAdded", "permissionsRemoved"),
                audit.stream().map(row -> row.get("field")).toList());
        assertEquals("[\"issue.comment\"]", audit.get(1).get("new_value"));
        assertEquals("[\"issue.edit\"]", audit.get(2).get("new_value"));
    }

    @Test
    void theLastRoleThatCanManageRolesCannotLoseThePermission() throws Exception {
        ApiResponse refused = app.send(HttpMethod.PUT, owner, rolesUrl() + "/" + adminRoleId,
                role("Admin", "issue.edit"));

        assertEquals(400, refused.status());
        assertEquals(12, jdbc.queryForObject("select count(*) from role_permissions where role_id = ?", Integer.class,
                adminRoleId));
    }

    @Test
    void theBuiltInMemberRoleCanBeEditedButNotDeleted() throws Exception {
        assertEquals(200, app.send(HttpMethod.PUT, owner, rolesUrl() + "/" + memberRoleId,
                role("Member", "issue.create")).status());
        assertEquals(400, app.send(HttpMethod.DELETE, owner, rolesUrl() + "/" + memberRoleId, null).status());
    }

    @Test
    void aRoleWithMembersCannotBeDeletedAnEmptyOneCan() throws Exception {
        assertEquals(400, app.send(HttpMethod.DELETE, owner, rolesUrl() + "/" + adminRoleId, null).status());

        UUID roleId = UUID.fromString(
                app.send(HttpMethod.POST, owner, rolesUrl(), role("Temp")).body().get("id").asString());

        assertEquals(204, app.send(HttpMethod.DELETE, owner, rolesUrl() + "/" + roleId, null).status());
        assertEquals(0, jdbc.queryForObject("select count(*) from roles where id = ?", Integer.class, roleId));
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from section_audit_log where section_id = ? and action = 'role.deleted'",
                Integer.class, sectionId));
    }

    @Test
    void changingRolesNeedsThePermissionToManageMembers() throws Exception {
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");

        assertEquals(403, app.send(HttpMethod.POST, member, rolesUrl(), role("Nope")).status());
        assertEquals(403, app.send(HttpMethod.DELETE, member, rolesUrl() + "/" + memberRoleId, null).status());
    }

    @Test
    void thePeopleOfARoleAreListedInTheOrderTheyWereAdded() throws Exception {
        TestPerson first = addToSection("Fiona First");
        TestPerson second = addToSection("Sven Second");

        JsonNode holders = app.get(owner, rolesUrl() + "/" + memberRoleId + "/members").body();

        assertEquals(List.of("Fiona First", "Sven Second"),
                holders.valueStream().map(row -> row.get("user").get("displayName").asString()).toList());
        assertEquals(List.of(first.id().toString(), second.id().toString()),
                holders.valueStream().map(row -> row.get("user").get("id").asString()).toList());
        assertEquals(true, holders.get(0).get("addedAt").asString().endsWith("Z"));
        assertEquals(1, app.get(owner, rolesUrl() + "/" + adminRoleId + "/members").body().size());
    }

    @Test
    void anAddedPersonMustBeAnActiveMemberOfTheWorkspaceAndNotInTheSectionYet() throws Exception {
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");
        UUID deactivated = app.addPlainMember(workspaceId, "Dana Deactivated", "Member", "DEACTIVATED");
        TestPerson stranger = app.newPerson("Sam Stranger");

        assertEquals(201, add(member.id(), memberRoleId).status());
        assertEquals(400, add(member.id(), memberRoleId).status());
        assertEquals(404, add(deactivated, memberRoleId).status());
        assertEquals(404, add(stranger.id(), memberRoleId).status());
        assertEquals(404, add(owner.id(), UUID.randomUUID()).status());
    }

    @Test
    void candidatesAreActiveWorkspaceMembersWhoAreNotInTheSectionYet() throws Exception {
        TestPerson inside = addToSection("Ines Inside");
        app.addPlainMember(workspaceId, "Olaf Outside", "Member", "ACTIVE");
        app.addPlainMember(workspaceId, "Dana Deactivated", "Member", "DEACTIVATED");

        JsonNode all = app.get(owner, candidatesUrl("")).body();
        assertEquals(List.of("Olaf Outside"), texts(all, "displayName"));

        assertEquals(List.of(), texts(app.get(owner, candidatesUrl("zzz")).body(), "displayName"));
        assertEquals(false, texts(all, "id").contains(inside.id().toString()));
    }

    @Test
    void theLastPersonWhoCanManageRolesCannotBeRemoved() throws Exception {
        TestPerson plain = addToSection("Pia Plain");

        assertEquals(204, app.send(HttpMethod.DELETE, owner, membersUrl() + "/" + plain.id(), null).status());
        assertEquals(400, app.send(HttpMethod.DELETE, owner, membersUrl() + "/" + owner.id(), null).status());
        assertEquals(404, app.send(HttpMethod.DELETE, owner, membersUrl() + "/" + plain.id(), null).status());
        assertEquals(1, jdbc.queryForObject("select count(*) from section_members where section_id = ?",
                Integer.class, sectionId));
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from section_audit_log where section_id = ? and action = 'member.removed'",
                Integer.class, sectionId));
    }

    @Test
    void theMembersTableShowsSectionRolesAndFiltersBySection() throws Exception {
        TestPerson inside = addToSection("Ines Inside");
        TestPerson outside = app.newPerson("Olaf Outside");
        app.addMember(workspaceId, outside, "Member", "ACTIVE");
        String url = "/api/workspaces/" + workspaceId + "/members";

        JsonNode everyone = app.get(owner, url).body();
        assertEquals(3, everyone.get("total").asInt());
        JsonNode insideRow = everyone.get("items").valueStream()
                .filter(row -> row.get("user").get("id").asString().equals(inside.id().toString()))
                .findFirst().orElseThrow();
        assertEquals("Platform", insideRow.get("sectionRoles").get(0).get("sectionName").asString());
        assertEquals("Member", insideRow.get("sectionRoles").get(0).get("roleName").asString());

        JsonNode inPlatform = app.get(owner, url + "?sectionId=" + sectionId).body();
        assertEquals(2, inPlatform.get("total").asInt());
        assertEquals(List.of("Ines Inside", "Olivia Owner"),
                inPlatform.get("items").valueStream().map(row -> row.get("user").get("displayName").asString()).toList());

        assertRefusedOn("sectionId", app.get(owner, url + "?sectionId=" + UUID.randomUUID()));
    }

    @Test
    void theWorkspaceSettingsListTheSectionsForTheMembersFilter() throws Exception {
        JsonNode settings = app.get(owner, "/api/workspaces/" + workspaceId + "/settings").body();

        assertEquals(List.of("Platform"), texts(settings.get("sections"), "name"));
        assertEquals(sectionId.toString(), settings.get("sections").get(0).get("id").asString());
    }

    // ---- helpers ---------------------------------------------------------

    private String sectionUrl() {
        return "/api/workspaces/" + workspaceId + "/sections/" + sectionId;
    }

    private String rolesUrl() {
        return sectionUrl() + "/roles";
    }

    private String membersUrl() {
        return sectionUrl() + "/members";
    }

    private String candidatesUrl(String search) {
        return sectionUrl() + "/member-candidates?search=" + search;
    }

    private String settingsUrl() {
        return "/api/workspaces/" + workspaceId + "/sections/by-key/PLAT/settings";
    }

    private static Map<String, Object> role(String name, String... permissionKeys) {
        return Map.of("name", name, "description", "", "permissionKeys", List.of(permissionKeys));
    }

    private static Map<String, Object> roleWithDescription(String name, String description, String... permissionKeys) {
        return Map.of("name", name, "description", description, "permissionKeys", List.of(permissionKeys));
    }

    private ApiResponse add(UUID userId, UUID roleId) throws Exception {
        return app.send(HttpMethod.POST, owner, membersUrl(), Map.of("userId", userId, "roleId", roleId));
    }

    private TestPerson addToSection(String displayName) throws Exception {
        TestPerson person = app.newPerson(displayName);
        app.addMember(workspaceId, person, "Member", "ACTIVE");
        assertEquals(201, add(person.id(), memberRoleId).status());
        // The rows are written one after the other, so their times differ.
        Thread.sleep(5);

        return person;
    }
}
