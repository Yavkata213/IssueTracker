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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The members table, who holds a workspace role, and handing roles out. */
@SpringBootTest
@AutoConfigureMockMvc
class WorkspaceMemberFlowTest {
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

    // ---- members table --------------------------------------------------

    @Test
    void theTableListsMembersWithTheirRoleCountersAndNoInvitationsOrSectionRoles() throws Exception {
        app.addPlainMember(workspaceId, "Bob Builder", "Member", "ACTIVE");
        app.addPlainMember(workspaceId, "Dana Gone", "Member", "DEACTIVATED");

        ApiResponse response = app.get(owner, membersUrl(""));
        assertEquals(200, response.status());

        JsonNode body = response.body();
        assertEquals(3, body.get("total").asInt());
        assertEquals(List.of("Bob Builder", "Dana Gone", "Olivia Owner"), names(body));
        assertEquals(3, body.get("counts").get("all").asInt());
        assertEquals(2, body.get("counts").get("active").asInt());
        assertEquals(0, body.get("counts").get("invited").asInt());
        assertEquals(1, body.get("counts").get("deactivated").asInt());

        JsonNode olivia = body.get("items").get(2);
        assertEquals("Owner", olivia.get("roleName").asString());
        assertEquals("ACTIVE", olivia.get("status").asString());
        assertEquals(owner.id().toString(), olivia.get("user").get("id").asString());
        assertTrue(olivia.get("user").get("email").asString().endsWith("@example.test"));
        assertTrue(olivia.get("invitation").isNull());
        assertTrue(olivia.get("lastActiveAt").isNull());
        assertTrue(olivia.get("joinedAt").asString().endsWith("Z"));
        assertEquals(0, olivia.get("sectionRoles").size());
    }

    @Test
    void theTableFiltersByStatusRoleAndSearchText() throws Exception {
        app.addPlainMember(workspaceId, "Bob Builder", "Member", "ACTIVE");
        app.addPlainMember(workspaceId, "100% Real_Name", "Member", "ACTIVE");
        app.addPlainMember(workspaceId, "Dana Gone", "Member", "DEACTIVATED");

        assertEquals(List.of("Dana Gone"), names(app.get(owner, membersUrl("?status=DEACTIVATED")).body()));
        assertEquals(List.of("100% Real_Name", "Bob Builder", "Olivia Owner"),
                names(app.get(owner, membersUrl("?status=ACTIVE")).body()));
        assertEquals(0, app.get(owner, membersUrl("?status=INVITED")).body().get("items").size());
        assertEquals(4, app.get(owner, membersUrl("?status=INVITED")).body().get("counts").get("all").asInt());

        UUID ownerRole = app.roleId(workspaceId, "Owner");
        assertEquals(List.of("Olivia Owner"), names(app.get(owner, membersUrl("?roleId=" + ownerRole)).body()));

        assertEquals(List.of("Bob Builder"), names(app.get(owner, membersUrl("?search= BUILD")).body()));
        // LIKE's own characters match literally.
        assertEquals(List.of("100% Real_Name"), names(app.get(owner, membersUrl("?search=% real_")).body()));
        assertEquals(List.of("100% Real_Name"), names(app.get(owner, membersUrl("?search=%")).body()));
        assertEquals(List.of(), names(app.get(owner, membersUrl("?search=nobody")).body()));
    }

    @Test
    void theTableIsSortedAndPagedByTheServer() throws Exception {
        for (int i = 1; i <= 5; i++) {
            app.addPlainMember(workspaceId, "Member %02d".formatted(i), "Member", "ACTIVE");
        }

        jdbc.update("update workspace_members set joined_at = joined_at + (? * interval '1 hour') where user_id in "
                + "(select id from users where display_name = ?)", 10, "Member 02");
        jdbc.update("update workspace_members set last_active_at = now() at time zone 'utc' where user_id in "
                + "(select id from users where display_name = ?)", "Member 04");

        JsonNode firstPage = app.get(owner, membersUrl("?size=4")).body();
        assertEquals(6, firstPage.get("total").asInt());
        assertEquals(List.of("Member 01", "Member 02", "Member 03", "Member 04"), names(firstPage));
        assertEquals(List.of("Member 05", "Olivia Owner"), names(app.get(owner, membersUrl("?size=4&page=1")).body()));
        assertEquals(0, app.get(owner, membersUrl("?size=4&page=2")).body().get("items").size());

        assertEquals("Member 02", names(app.get(owner, membersUrl("?sort=joined")).body()).getFirst());
        assertEquals("Member 04", names(app.get(owner, membersUrl("?sort=lastActive")).body()).getFirst());
    }

    @Test
    void badTableParametersAreRefusedWithTheNameOfTheField() throws Exception {
        assertRefusedOn("size", app.get(owner, membersUrl("?size=0")));
        assertRefusedOn("size", app.get(owner, membersUrl("?size=101")));
        assertRefusedOn("page", app.get(owner, membersUrl("?page=-1")));
        assertRefusedOn("sort", app.get(owner, membersUrl("?sort=popularity")));
        assertRefusedOn("roleId", app.get(owner, membersUrl("?roleId=" + UUID.randomUUID())));
        assertRefusedOn("sectionId", app.get(owner, membersUrl("?sectionId=" + UUID.randomUUID())));
        assertRefusedOn("search", app.get(owner, membersUrl("?search=" + "x".repeat(101))));
        assertRefusedOn("status", app.get(owner, membersUrl("?status=NOPE")));
        assertRefusedOn("roleId", app.get(owner, membersUrl("?roleId=" + roleOfAnotherWorkspace())));
    }

    @Test
    void theTableNeedsThePermissionToViewMembers() throws Exception {
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");
        TestPerson stranger = app.newPerson("Sam Stranger");

        assertEquals(403, app.get(member, membersUrl("")).status());
        assertEquals(404, app.get(stranger, membersUrl("")).status());
        assertEquals(401, app.get(null, membersUrl("")).status());

        app.grant(workspaceId, "Member", "workspace.members.view");
        assertEquals(200, app.get(member, membersUrl("")).status());
    }

    // ---- who holds a role -----------------------------------------------

    @Test
    void aRoleListsItsHoldersInTheOrderTheyJoined() throws Exception {
        UUID first = app.addPlainMember(workspaceId, "First Joiner", "Member", "ACTIVE");
        jdbc.update("update workspace_members set joined_at = joined_at - interval '1 day' where user_id = ?", first);
        app.addPlainMember(workspaceId, "Second Joiner", "Member", "ACTIVE");

        ApiResponse response = app.get(owner, roleUrl("Member", "/members"));

        assertEquals(200, response.status());
        assertEquals(List.of("First Joiner", "Second Joiner"), userNames(response.body()));
        assertTrue(response.body().get(0).get("addedAt").asString().endsWith("Z"));
        assertEquals(403, app.get(plainMember("Mia Member"), roleUrl("Member", "/members")).status());
    }

    @Test
    void candidatesAreActiveMembersWithAnotherRoleExceptTheOwner() throws Exception {
        UUID helper = createRole("Helper");
        app.addPlainMember(workspaceId, "Anna Member", "Member", "ACTIVE");
        app.addPlainMember(workspaceId, "Ben Helper", "Helper", "ACTIVE");
        app.addPlainMember(workspaceId, "Cleo Gone", "Member", "DEACTIVATED");

        assertEquals(List.of("Anna Member"), userNames(app.get(owner, candidatesUrl(helper, "")).body()));
        assertEquals(List.of("Anna Member"), userNames(app.get(owner, candidatesUrl(helper, "?search=ANNA")).body()));
        assertEquals(List.of(), userNames(app.get(owner, candidatesUrl(helper, "?search=ben")).body()));
        // For the Member role: Ben holds another role; the owner is never offered.
        assertEquals(List.of("Ben Helper"), userNames(app.get(owner, candidatesUrl(app.roleId(workspaceId, "Member"), "")).body()));
        assertRefusedOn("search", app.get(owner, candidatesUrl(helper, "?search=" + "x".repeat(101))));
    }

    @Test
    void aRoleIsHandedOutAndTakenBackWithAuditEntries() throws Exception {
        UUID helper = createRole("Helper");
        UUID person = app.addPlainMember(workspaceId, "Anna Member", "Member", "ACTIVE");

        ApiResponse assigned = app.send(HttpMethod.PUT, owner, membersUrl("/" + person + "/role"),
                Map.of("roleId", helper.toString()));

        assertEquals(200, assigned.status());
        assertEquals("Anna Member", assigned.body().get("user").get("displayName").asString());
        assertTrue(assigned.body().get("addedAt").asString().endsWith("Z"));
        assertEquals(helper, roleOf(person));

        JsonNode details = json.readTree(jdbc.queryForObject("""
                select details::text from workspace_audit_log where workspace_id = ? and action = 'member.role.changed'""",
                String.class, workspaceId));
        assertEquals("Member", details.get("from").asString());
        assertEquals("Helper", details.get("to").asString());

        assertEquals(204, app.send(HttpMethod.DELETE, owner, roleUrl("Helper", "/members/" + person), null).status());
        assertEquals(app.roleId(workspaceId, "Member"), roleOf(person));
        assertEquals(2, jdbc.queryForObject("""
                select count(*) from workspace_audit_log where workspace_id = ? and action = 'member.role.changed'""",
                Long.class, workspaceId));
    }

    @Test
    void theOwnerRoleCannotBeHandedOutAndTheOwnersRoleCannotBeChanged() throws Exception {
        UUID helper = createRole("Helper");
        UUID person = app.addPlainMember(workspaceId, "Anna Member", "Member", "ACTIVE");

        assertRefusedOn("roleId", app.send(HttpMethod.PUT, owner, membersUrl("/" + person + "/role"),
                Map.of("roleId", app.roleId(workspaceId, "Owner").toString())));

        ApiResponse onOwner = app.send(HttpMethod.PUT, owner, membersUrl("/" + owner.id() + "/role"),
                Map.of("roleId", helper.toString()));
        assertEquals(403, onOwner.status());
        assertEquals("FORBIDDEN", onOwner.code());
        assertEquals(app.roleId(workspaceId, "Owner"), roleOf(owner.id()));
    }

    @Test
    void roleChangesStayInsideTheWorkspace() throws Exception {
        UUID helper = createRole("Helper");
        UUID person = app.addPlainMember(workspaceId, "Anna Member", "Member", "ACTIVE");
        TestPerson otherOwner = app.newPerson("Otto Other");
        UUID otherWorkspace = app.createWorkspace(otherOwner);
        UUID foreignRole = app.roleId(otherWorkspace, "Member");

        assertEquals(404, app.send(HttpMethod.PUT, owner, membersUrl("/" + person + "/role"),
                Map.of("roleId", foreignRole.toString())).status());
        assertEquals(404, app.send(HttpMethod.PUT, owner, membersUrl("/" + otherOwner.id() + "/role"),
                Map.of("roleId", helper.toString())).status());
        assertEquals(404, app.send(HttpMethod.PUT, owner, membersUrl("/" + UUID.randomUUID() + "/role"),
                Map.of("roleId", helper.toString())).status());
        assertEquals(app.roleId(otherWorkspace, "Owner"), roleOf(otherOwner.id()));
        assertEquals(app.roleId(workspaceId, "Member"), roleOf(person));
    }

    @Test
    void takingBackARoleNeedsAHolderAndAnotherDefault() throws Exception {
        createRole("Helper");
        UUID holder = app.addPlainMember(workspaceId, "Ben Helper", "Helper", "ACTIVE");
        UUID bystander = app.addPlainMember(workspaceId, "Anna Member", "Member", "ACTIVE");

        // The person does not hold that role.
        assertEquals(404, app.send(HttpMethod.DELETE, owner, roleUrl("Helper", "/members/" + bystander), null).status());
        // Members of the default role have nothing to go back to.
        assertEquals(400, app.send(HttpMethod.DELETE, owner, roleUrl("Member", "/members/" + bystander), null).status());
        assertEquals(204, app.send(HttpMethod.DELETE, owner, roleUrl("Helper", "/members/" + holder), null).status());
    }

    @Test
    void handingOutRolesNeedsItsOwnPermission() throws Exception {
        UUID helper = createRole("Helper");
        UUID person = app.addPlainMember(workspaceId, "Anna Member", "Member", "ACTIVE");
        TestPerson member = plainMember("Mia Member");

        assertEquals(403, app.send(HttpMethod.PUT, member, membersUrl("/" + person + "/role"),
                Map.of("roleId", helper.toString())).status());
        assertEquals(403, app.get(member, candidatesUrl(helper, "")).status());
        assertEquals(403, app.send(HttpMethod.DELETE, member, roleUrl("Member", "/members/" + person), null).status());
        assertEquals(app.roleId(workspaceId, "Member"), roleOf(person));
    }

    // ---- helpers --------------------------------------------------------

    private String membersUrl(String suffix) {
        return "/api/workspaces/" + workspaceId + "/members" + suffix;
    }

    private String roleUrl(String roleName, String suffix) {
        return "/api/workspaces/" + workspaceId + "/roles/" + app.roleId(workspaceId, roleName) + suffix;
    }

    private String candidatesUrl(UUID roleId, String query) {
        return "/api/workspaces/" + workspaceId + "/roles/" + roleId + "/member-candidates" + query;
    }

    private UUID createRole(String name) throws Exception {
        ApiResponse created = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/roles",
                Map.of("name", name, "description", "", "permissionKeys", List.of()));
        assertEquals(201, created.status());

        return UUID.fromString(created.body().get("id").asString());
    }

    private TestPerson plainMember(String displayName) throws Exception {
        TestPerson person = app.newPerson(displayName);
        app.addMember(workspaceId, person, "Member", "ACTIVE");

        return person;
    }

    private UUID roleOfAnotherWorkspace() throws Exception {
        return app.roleId(app.createWorkspace(app.newPerson("Otto Other")), "Member");
    }

    private UUID roleOf(UUID userId) {
        return jdbc.queryForObject("select role_id from workspace_members where user_id = ? order by joined_at limit 1",
                UUID.class, userId);
    }

    private static List<String> names(JsonNode page) {
        return page.get("items").valueStream().map(row -> row.get("user").get("displayName").asString()).toList();
    }

    private static List<String> userNames(JsonNode array) {
        return array.valueStream()
                .map(row -> {
                    JsonNode user = row.has("user")
                            ? row.get("user")
                            : row;
                    return user.get("displayName").asString();
                })
                .toList();
    }
}
