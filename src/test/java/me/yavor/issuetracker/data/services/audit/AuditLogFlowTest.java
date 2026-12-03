package me.yavor.issuetracker.data.services.audit;

import me.yavor.issuetracker.data.entities.account.User;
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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Reading the workspace audit log: who may, paging, and what is (not) returned. */
@SpringBootTest
@AutoConfigureMockMvc
class AuditLogFlowTest {
    private static final String PASSWORD = "Correct-Horse-2026";
    private static final String AUDIT_PERMISSION = "workspace.sections.audit.view";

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

    @Test
    void theOwnerSeesTheEntryOfTheCreationWithoutTheClientAddress() throws Exception {
        TestPerson owner = newPerson("Olivia Owner");
        UUID workspaceId = createWorkspace(owner);

        MvcResult result = read(owner, workspaceId, "");
        assertEquals(200, result.getResponse().getStatus());

        JsonNode page = body(result);
        assertEquals(1, page.get("entries").size());
        assertTrue(page.get("nextBefore").isNull());

        JsonNode entry = page.get("entries").get(0);
        assertEquals("workspace.created", entry.get("action").asString());
        assertEquals("WORKSPACE", entry.get("targetType").asString());
        assertEquals(workspaceId.toString(), entry.get("targetId").asString());
        assertEquals(owner.id().toString(), entry.get("actorId").asString());
        assertEquals("Olivia Owner", entry.get("actorName").asString());
        assertTrue(entry.get("details").isNull());
        assertTrue(entry.get("createdAt").asString().endsWith("Z"), entry.get("createdAt").asString());
        assertFalse(entry.has("ipAddress"));
        assertFalse(result.getResponse().getContentAsString().contains("ipAddress"));
    }

    @Test
    void entriesComeNewestFirstInPagesAndOnlyOfThisWorkspace() throws Exception {
        TestPerson owner = newPerson("Olivia Owner");
        UUID workspaceId = createWorkspace(owner);
        UUID otherWorkspace = createWorkspace(owner);

        for (int i = 0; i < 4; i++) {
            addEntry(workspaceId, owner, "role.updated");
        }

        addEntry(otherWorkspace, owner, "role.deleted");

        List<Long> seen = new ArrayList<>();
        String query = "?limit=2";
        int pages = 0;

        while (query != null) {
            JsonNode page = body(read(owner, workspaceId, query));
            pages++;

            for (JsonNode entry : page.get("entries")) {
                assertTrue(List.of("workspace.created", "role.updated").contains(entry.get("action").asString()));
                seen.add(entry.get("id").asLong());
            }

            query = page.get("nextBefore").isNull()
                    ? null
                    : "?limit=2&before=" + page.get("nextBefore").asLong();
        }

        // 1 creation + 4 updates, two per page: 3 pages, strictly descending, each entry once.
        assertEquals(5, seen.size());
        assertEquals(3, pages);
        assertEquals(seen.stream().sorted(Comparator.reverseOrder()).toList(), seen);
        assertEquals(5, seen.stream().distinct().count());
    }

    @Test
    void aMemberWithoutThePermissionIsRefusedUntilTheirRoleHasIt() throws Exception {
        TestPerson owner = newPerson("Olivia Owner");
        UUID workspaceId = createWorkspace(owner);
        TestPerson member = newPerson("Mia Member");
        addMember(workspaceId, member, "Member", "ACTIVE");

        MvcResult refused = read(member, workspaceId, "");
        assertEquals(403, refused.getResponse().getStatus());
        assertEquals("FORBIDDEN", body(refused).get("code").asString());

        jdbc.update("""
                insert into role_permissions (role_id, permission_id)
                select r.id, p.id from roles r, permissions p
                where r.workspace_id = ? and r.name = 'Member' and p.key = ?""", workspaceId, AUDIT_PERMISSION);

        assertEquals(200, read(member, workspaceId, "").getResponse().getStatus());
    }

    @Test
    void strangersAndFormerMembersLearnNothingAboutTheWorkspace() throws Exception {
        TestPerson owner = newPerson("Olivia Owner");
        UUID workspaceId = createWorkspace(owner);
        TestPerson stranger = newPerson("Sam Stranger");
        TestPerson deactivated = newPerson("Dana Deactivated");
        addMember(workspaceId, deactivated, "Owner", "DEACTIVATED");

        assertEquals(404, read(stranger, workspaceId, "").getResponse().getStatus());
        assertEquals(404, read(deactivated, workspaceId, "").getResponse().getStatus());
        assertEquals(404, read(owner, UUID.randomUUID(), "").getResponse().getStatus());

        // The owner of another workspace has the permission there, not here.
        TestPerson otherOwner = newPerson("Otto Other");
        createWorkspace(otherOwner);
        assertEquals(404, read(otherOwner, workspaceId, "").getResponse().getStatus());
    }

    @Test
    void badPagingInputIsRejectedWithTheNameOfTheField() throws Exception {
        TestPerson owner = newPerson("Olivia Owner");
        UUID workspaceId = createWorkspace(owner);

        for (String query : List.of("?limit=0", "?limit=101", "?limit=-5")) {
            assertField("limit", read(owner, workspaceId, query));
        }

        assertField("before", read(owner, workspaceId, "?before=0"));
        assertField("before", read(owner, workspaceId, "?before=abc"));
        assertEquals(200, read(owner, workspaceId, "?limit=100").getResponse().getStatus());
    }

    @Test
    void aMissingOrBadTokenIsRefused() throws Exception {
        UUID workspaceId = createWorkspace(newPerson("Olivia Owner"));
        String url = "/api/workspaces/" + workspaceId + "/audit-log";

        assertEquals(401, send(get(url)).getResponse().getStatus());
        assertEquals(401, send(get(url).header("Authorization", "Bearer nonsense")).getResponse().getStatus());
    }

    @Test
    void theNameOfADeletedAccountIsEmptyButTheEntryStays() throws Exception {
        TestPerson owner = newPerson("Olivia Owner");
        UUID workspaceId = createWorkspace(owner);
        TestPerson actor = newPerson("Gone Soon");
        addMember(workspaceId, actor, "Owner", "ACTIVE");
        addEntry(workspaceId, actor, "role.updated");
        jdbc.update("delete from workspace_members where user_id = ?", actor.id());
        jdbc.update("delete from users where id = ?", actor.id());

        JsonNode entries = body(read(owner, workspaceId, "")).get("entries");
        JsonNode newest = entries.get(0);
        assertEquals("role.updated", newest.get("action").asString());
        assertTrue(newest.get("actorId").isNull());
        assertTrue(newest.get("actorName").isNull());
    }

    // ---- helpers --------------------------------------------------------

    private TestPerson newPerson(String displayName) throws Exception {
        User user = new User();
        user.setEmail(UUID.randomUUID() + "@example.test");
        user.setDisplayName(displayName);
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setEmailVerifiedAt(DateUtils.now());
        UUID id = userRepository.saveAndFlush(user).getId();

        MvcResult signedIn = send(post("/api/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", user.getEmail(), "password", PASSWORD))));
        assertEquals(200, signedIn.getResponse().getStatus());

        return new TestPerson(id, body(signedIn).get("accessToken").asString());
    }

    private UUID createWorkspace(TestPerson owner) throws Exception {
        String slug = "ws-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        MvcResult created = send(post("/api/workspaces").header("Authorization", owner.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name", "Audit test", "slug", slug))));
        assertEquals(201, created.getResponse().getStatus());

        return UUID.fromString(body(created).get("id").asString());
    }

    private void addMember(UUID workspaceId, TestPerson person, String roleName, String status) {
        jdbc.update("""
                insert into workspace_members (workspace_id, user_id, role_id, status)
                select ?, ?, r.id, cast(? as member_status) from roles r where r.workspace_id = ? and r.name = ?""",
                workspaceId, person.id(), status, workspaceId, roleName);
    }

    private void addEntry(UUID workspaceId, TestPerson actor, String action) {
        jdbc.update("""
                insert into workspace_audit_log (workspace_id, actor_id, action, target_type)
                values (?, ?, ?, 'ROLE')""", workspaceId, actor.id(), action);
    }

    private MvcResult read(TestPerson person, UUID workspaceId, String query) throws Exception {
        return send(get("/api/workspaces/" + workspaceId + "/audit-log" + query)
                .header("Authorization", person.bearer()));
    }

    private MvcResult send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private void assertField(String field, MvcResult result) throws Exception {
        assertEquals(400, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        assertEquals("VALIDATION", body(result).get("code").asString());
        assertEquals(field, body(result).get("field").asString());
    }
}
