package me.yavor.issuetracker.data.services.workspace;

import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.utils.accounts.TestPerson;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Creating and listing workspaces against a real PostgreSQL database (profile "test"). */
@SpringBootTest
@AutoConfigureMockMvc
class WorkspaceFlowTest {
    private static final String PASSWORD = "Correct-Horse-2026";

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

    // ---- tests ----------------------------------------------------------

    @Test
    void aNewWorkspaceStartsWithTheOwnerAndMemberRolesOnly() throws Exception {
        TestPerson owner = newPerson();
        String slug = newSlug();

        MvcResult created = createWorkspace(owner, "  Acme Studio ", slug);
        assertEquals(201, created.getResponse().getStatus());

        JsonNode workspace = body(created);
        UUID workspaceId = UUID.fromString(workspace.get("id").asString());
        assertEquals("Acme Studio", workspace.get("name").asString());
        assertEquals(slug, workspace.get("slug").asString());
        assertEquals(owner.id().toString(), workspace.get("ownerId").asString());
        assertTrue(workspace.get("logoUrl").isNull());

        // Two workspace roles, nothing else: no section roles, no section, no statuses.
        List<Map<String, Object>> roles = jdbc.queryForList(
                "select id, name, scope::text as scope, section_id, is_system from roles where workspace_id = ? order by name",
                workspaceId);
        assertEquals(List.of("Member", "Owner"), roles.stream().map(row -> (String) row.get("name")).toList());
        assertTrue(roles.stream().allMatch(row -> "WORKSPACE".equals(row.get("scope")) && row.get("section_id") == null));

        UUID memberRole = roleId(roles, "Member");
        UUID ownerRole = roleId(roles, "Owner");
        assertEquals(memberRole.toString(), workspace.get("defaultRoleId").asString());
        assertEquals(memberRole, jdbc.queryForObject("select default_role_id from workspaces where id = ?", UUID.class, workspaceId));
        assertTrue(isSystem(roles, "Owner"));
        assertFalse(isSystem(roles, "Member"));

        // The owner holds every workspace permission; new members can see all sections.
        assertEquals(PermissionKey.ofScope(RoleScope.WORKSPACE).stream().map(PermissionKey::key).collect(Collectors.toSet()),
                permissionsOf(ownerRole));
        assertEquals(Set.of("workspace.sections.view"), permissionsOf(memberRole));

        Map<String, Object> membership = jdbc.queryForMap(
                "select user_id, role_id, status::text as status from workspace_members where workspace_id = ?", workspaceId);
        assertEquals(owner.id(), membership.get("user_id"));
        assertEquals(ownerRole, membership.get("role_id"));
        assertEquals("ACTIVE", membership.get("status"));

        for (String table : List.of("sections", "statuses", "categories", "section_members", "issues")) {
            assertEquals(0, count(table, workspaceId), table);
        }

        // One audit entry, written with the change, without personal data.
        Map<String, Object> audit = jdbc.queryForMap("""
                select action, target_type, target_id, actor_id, details::text as details, host(ip_address) as ip
                from workspace_audit_log where workspace_id = ?""", workspaceId);
        assertEquals("workspace.created", audit.get("action"));
        assertEquals("WORKSPACE", audit.get("target_type"));
        assertEquals(workspaceId, audit.get("target_id"));
        assertEquals(owner.id(), audit.get("actor_id"));
        assertNull(audit.get("details"));
        assertNotNull(audit.get("ip"));
    }

    @Test
    void theListShowsTheWorkspacesOfTheSignedInUserWithTheirRole() throws Exception {
        TestPerson alice = newPerson();
        TestPerson bob = newPerson();

        assertEquals(0, body(send(get("/api/workspaces").header("Authorization", alice.bearer()))).size());

        idOf(createWorkspace(alice, "beta", newSlug()));
        UUID first = idOf(createWorkspace(alice, "Alpha", newSlug()));

        JsonNode list = body(send(get("/api/workspaces").header("Authorization", alice.bearer())));
        assertEquals(2, list.size());
        // Sorted by name, ignoring case.
        assertEquals(first.toString(), list.get(0).get("id").asString());
        assertEquals("Owner", list.get(0).get("roleName").asString());
        assertEquals(1, list.get(0).get("memberCount").asInt());
        assertEquals(14, list.get(0).get("permissions").size());
        assertEquals(alice.id().toString(), list.get(0).get("ownerId").asString());

        // Someone else sees none of it until they are a member.
        assertEquals(0, body(send(get("/api/workspaces").header("Authorization", bob.bearer()))).size());

        UUID memberRole = jdbc.queryForObject("select default_role_id from workspaces where id = ?", UUID.class, first);
        jdbc.update("insert into workspace_members (workspace_id, user_id, role_id) values (?, ?, ?)", first, bob.id(), memberRole);

        JsonNode bobs = body(send(get("/api/workspaces").header("Authorization", bob.bearer())));
        assertEquals(1, bobs.size());
        assertEquals(first.toString(), bobs.get(0).get("id").asString());
        assertEquals("Member", bobs.get(0).get("roleName").asString());
        assertEquals(2, bobs.get(0).get("memberCount").asInt());
        assertEquals(List.of("workspace.sections.view"),
                StreamSupport.stream(bobs.get(0).get("permissions").spliterator(), false).map(JsonNode::asString).toList());

        // A deactivated member cannot use the workspace any more.
        jdbc.update("update workspace_members set status = 'DEACTIVATED' where workspace_id = ? and user_id = ?", first, bob.id());
        assertEquals(0, body(send(get("/api/workspaces").header("Authorization", bob.bearer()))).size());
        assertEquals(2, body(send(get("/api/workspaces").header("Authorization", alice.bearer()))).size());
    }

    @Test
    void invalidInputNamesTheField() throws Exception {
        TestPerson person = newPerson();

        assertField("name", createWorkspace(person, "   ", newSlug()));
        assertField("name", createWorkspace(person, "n".repeat(61), newSlug()));
        assertField("name", sendJson(person, Map.of("slug", newSlug())));
        assertField("slug", sendJson(person, Map.of("name", "Acme")));

        for (String slug : List.of("ab", "Upper-Case", "a--b", "-abc", "abc-", "with space", "a".repeat(41), "admin", "www")) {
            assertField("slug", createWorkspace(person, "Acme", slug));
        }

        MvcResult unreadable = send(post("/api/workspaces").header("Authorization", person.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{"));
        assertEquals(400, unreadable.getResponse().getStatus());

        assertEquals(0, ownedBy(person));
        // Surrounding spaces of the slug are removed, not refused.
        String slug = newSlug();
        assertEquals(201, createWorkspace(person, "Acme", "  " + slug + " ").getResponse().getStatus());
    }

    @Test
    void aSlugBelongsToOneWorkspace() throws Exception {
        String slug = newSlug();

        assertEquals(201, createWorkspace(newPerson(), "First", slug).getResponse().getStatus());

        MvcResult taken = createWorkspace(newPerson(), "Second", slug);
        assertField("slug", taken);
        assertEquals("This URL is already used by another workspace.", body(taken).get("message").asString());
    }

    @Test
    void anAccountOwnsAtMostFiveWorkspaces() throws Exception {
        TestPerson person = newPerson();

        for (int index = 0; index < 5; index++) {
            assertEquals(201, createWorkspace(person, "Workspace " + index, newSlug()).getResponse().getStatus());
        }

        MvcResult sixth = createWorkspace(person, "One too many", newSlug());
        assertEquals(400, sixth.getResponse().getStatus());
        assertEquals("You can own at most 5 workspaces.", body(sixth).get("message").asString());
        assertTrue(body(sixth).get("field").isNull());
        assertEquals(5, ownedBy(person));

        // The limit is per account.
        assertEquals(201, createWorkspace(newPerson(), "Fresh start", newSlug()).getResponse().getStatus());
    }

    @Test
    void theLimitHoldsWhenRequestsArriveAtTheSameTime() throws Exception {
        TestPerson person = newPerson();

        List<Callable<MvcResult>> requests = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            String name = "Rush " + index;
            requests.add(() -> createWorkspace(person, name, newSlug()));
        }

        List<MvcResult> results = inParallel(requests);

        assertEquals(5, results.stream().filter(result -> result.getResponse().getStatus() == 201).count());
        assertEquals(3, results.stream().filter(result -> result.getResponse().getStatus() == 400).count());
        assertEquals(5, ownedBy(person));
    }

    @Test
    void twoPeopleChoosingTheSameAddressAtTheSameTimeGetOneWorkspace() throws Exception {
        TestPerson first = newPerson();
        TestPerson second = newPerson();
        String slug = newSlug();

        List<MvcResult> results = inParallel(List.of(
                () -> createWorkspace(first, "Same", slug),
                () -> createWorkspace(second, "Same", slug)));

        assertEquals(1, results.stream().filter(result -> result.getResponse().getStatus() == 201).count());
        // The loser is told the address is taken (400), or lost the race at the unique index (409).
        assertTrue(results.stream().map(result -> result.getResponse().getStatus()).allMatch(status -> status == 201 || status == 400 || status == 409));
        assertEquals(1, jdbc.queryForObject("select count(*) from workspaces where slug = ?", Integer.class, slug));
        // Nothing of the failed attempt stays behind: the one workspace has its two roles and one member.
        assertEquals(2, jdbc.queryForObject("""
                select count(*) from roles r join workspaces w on w.id = r.workspace_id where w.slug = ?""", Integer.class, slug));
        assertEquals(1, jdbc.queryForObject("""
                select count(*) from workspace_members m join workspaces w on w.id = m.workspace_id where w.slug = ?""", Integer.class, slug));
    }

    @Test
    void aClosedAccountIsTreatedAsSignedOut() throws Exception {
        TestPerson person = newPerson();
        jdbc.update("update users set is_active = false where id = ?", person.id());

        // The access token is still valid for a while, the account is not.
        assertEquals(401, createWorkspace(person, "Acme", newSlug()).getResponse().getStatus());
        assertEquals(401, send(get("/api/workspaces").header("Authorization", person.bearer())).getResponse().getStatus());
        assertEquals(0, ownedBy(person));
    }

    @Test
    void theAuditEntryKeepsTheClientAddressWithoutItsScope() throws Exception {
        TestPerson person = newPerson();

        MvcResult created = send(post("/api/workspaces").header("Authorization", person.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name", "Acme", "slug", newSlug())))
                .with(request -> {
                    request.setRemoteAddr("fe80:0:0:0:1:2:3:4%eth0");
                    return request;
                }));

        assertEquals(201, created.getResponse().getStatus());
        assertEquals("fe80::1:2:3:4", jdbc.queryForObject(
                "select host(ip_address) from workspace_audit_log where workspace_id = ?", String.class, idOf(created)));
    }

    @Test
    void signingInIsRequired() throws Exception {
        assertEquals(401, send(post("/api/workspaces").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Acme\",\"slug\":\"acme-corp\"}")).getResponse().getStatus());
        assertEquals(401, send(get("/api/workspaces")).getResponse().getStatus());
        assertEquals(401, send(get("/api/workspaces").header("Authorization", "Bearer nonsense")).getResponse().getStatus());
    }

    // ---- helpers --------------------------------------------------------

    private TestPerson newPerson() throws Exception {
        User user = new User();
        user.setEmail(UUID.randomUUID() + "@example.test");
        user.setDisplayName("Test TestPerson");
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setEmailVerifiedAt(DateUtils.now());
        UUID id = userRepository.saveAndFlush(user).getId();

        MvcResult signedIn = send(post("/api/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", user.getEmail(), "password", PASSWORD))));
        assertEquals(200, signedIn.getResponse().getStatus());

        return new TestPerson(id, body(signedIn).get("accessToken").asString());
    }

    private static String newSlug() {
        return "ws-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private MvcResult createWorkspace(TestPerson person, String name, String slug) throws Exception {
        return sendJson(person, Map.of("name", name, "slug", slug));
    }

    private MvcResult sendJson(TestPerson person, Map<String, String> body) throws Exception {
        return send(post("/api/workspaces").header("Authorization", person.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private MvcResult send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private UUID idOf(MvcResult created) throws Exception {
        assertEquals(201, created.getResponse().getStatus());
        return UUID.fromString(body(created).get("id").asString());
    }

    private void assertField(String field, MvcResult result) throws Exception {
        assertEquals(400, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        assertEquals("VALIDATION", body(result).get("code").asString());
        assertEquals(field, body(result).get("field").asString());
    }

    private long ownedBy(TestPerson person) {
        return jdbc.queryForObject("select count(*) from workspaces where owner_id = ?", Long.class, person.id());
    }

    private long count(String table, UUID workspaceId) {
        return jdbc.queryForObject("select count(*) from " + table + " where workspace_id = ?", Long.class, workspaceId);
    }

    private Set<String> permissionsOf(UUID roleId) {
        return Set.copyOf(jdbc.queryForList("""
                select p.key from role_permissions rp join permissions p on p.id = rp.permission_id
                where rp.role_id = ?""", String.class, roleId));
    }

    private static UUID roleId(List<Map<String, Object>> roles, String name) {
        return roles.stream().filter(row -> name.equals(row.get("name"))).map(row -> (UUID) row.get("id")).findFirst().orElseThrow();
    }

    private static boolean isSystem(List<Map<String, Object>> roles, String name) {
        return roles.stream().filter(row -> name.equals(row.get("name"))).map(row -> (Boolean) row.get("is_system")).findFirst().orElseThrow();
    }

    /** Starts all requests together and waits for every answer. */
    private static List<MvcResult> inParallel(List<Callable<MvcResult>> requests) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(requests.size());

        try {
            List<Future<MvcResult>> futures = new ArrayList<>();

            for (Callable<MvcResult> request : requests) {
                futures.add(pool.submit(request));
            }

            List<MvcResult> results = new ArrayList<>();

            for (Future<MvcResult> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }

            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
