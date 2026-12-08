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
import tools.jackson.databind.json.JsonMapper;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static me.yavor.issuetracker.utils.accounts.TestApp.assertRefusedOn;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Adding, answering, editing and deleting comments. */
@SpringBootTest
@AutoConfigureMockMvc
class IssueCommentFlowTest {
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
    private TestPerson member;
    private UUID workspaceId;
    private UUID sectionId;
    private String issueId;

    @BeforeEach
    void setUp() throws Exception {
        app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        owner = app.newPerson("Olivia Owner");
        member = app.newPerson("Mia Member");
        workspaceId = app.createWorkspace(owner);
        app.addMember(workspaceId, member, "Member", "ACTIVE");

        ApiResponse section = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Platform", "key", "PLAT", "icon", "folder", "description", ""));
        sectionId = UUID.fromString(section.body().get("id").asString());

        String status = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId
                + "/statuses", Map.of("name", "To do", "color", "#111111")).body().get("id").asString();
        issueId = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId + "/issues",
                Map.of("statusId", status, "title", "Talk about it")).body().get("id").asString();
    }

    @Test
    void aCommentIsAddedAndShownWithTheIssue() throws Exception {
        ApiResponse added = add(member, "  Looks good  ", null);

        assertEquals(201, added.status(), String.valueOf(added.body()));
        assertEquals("Looks good", added.body().get("body").asString());
        assertEquals(member.id().toString(), added.body().get("author").get("id").asString());
        assertTrue(added.body().get("parentCommentId").isNull());
        assertTrue(added.body().get("editedAt").isNull());
        assertTrue(added.body().get("deletedAt").isNull());

        ApiResponse detail = app.get(owner, "/api/workspaces/" + workspaceId + "/issues/by-key/PLAT-1");

        assertEquals(1, detail.body().get("comments").size());
        assertEquals("Looks good", detail.body().get("comments").get(0).get("body").asString());
        assertEquals(1, auditCount("comment.added"));
    }

    @Test
    void badCommentsAreRefused() throws Exception {
        assertRefusedOn("body", add(owner, "   ", null));
        assertRefusedOn("body", add(owner, "x".repeat(5001), null));
        assertEquals(404, add(owner, "Hi", UUID.randomUUID().toString()).status());
        assertEquals(0, commentCount());
    }

    @Test
    void commentingNeedsThePermissionAndTheSection() throws Exception {
        jdbc.update("""
                delete from role_permissions where role_id = (select id from roles where section_id = ? and name = 'Member')
                and permission_id = (select id from permissions where key = 'issue.comment')""", sectionId);
        assertEquals(403, add(member, "Not allowed", null).status());

        TestPerson outsider = app.newPerson("Otto Outsider");
        assertEquals(404, add(outsider, "Who am I", null).status());
        assertEquals(401, app.send(HttpMethod.POST, null, commentsUrl(), Map.of("body", "x")).status());
    }

    @Test
    void aReplyToAReplyIsStoredUnderTheTopLevelComment() throws Exception {
        String top = id(add(owner, "Top", null));
        ApiResponse reply = add(member, "Reply", top);
        ApiResponse deeper = add(owner, "Deeper", id(reply));

        assertEquals(201, reply.status());
        assertEquals(top, reply.body().get("parentCommentId").asString());
        assertEquals(top, deeper.body().get("parentCommentId").asString());
    }

    @Test
    void aCommentOfAnotherIssueCannotBeAnswered() throws Exception {
        String foreign = id(add(owner, "Here", null));
        String status = jdbc.queryForObject("select id::text from statuses where section_id = ?", String.class, sectionId);
        String other = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections/" + sectionId + "/issues",
                Map.of("statusId", status, "title", "Other")).body().get("id").asString();

        ApiResponse response = app.send(HttpMethod.POST, owner, commentsUrl(other), body("There", foreign));

        assertEquals(404, response.status());
    }

    @Test
    void onlyTheAuthorEditsAndTheEditIsMarked() throws Exception {
        String id = id(add(member, "First", null));

        assertEquals(403, edit(owner, id, "Hijacked").status());
        assertRefusedOn("body", edit(member, id, " "));

        ApiResponse edited = edit(member, id, "Second");

        assertEquals(200, edited.status(), String.valueOf(edited.body()));
        assertEquals("Second", edited.body().get("body").asString());
        assertFalse(edited.body().get("editedAt").isNull());
        assertEquals(1, auditCount("comment.edited"));

        // The same text again changes nothing.
        edit(member, id, "Second");
        assertEquals(1, auditCount("comment.edited"));
    }

    @Test
    void aCommentWithRepliesStaysAsATombstoneAndOthersAreRemoved() throws Exception {
        String top = id(add(owner, "Top", null));
        String first = id(add(member, "One", top));
        String second = id(add(owner, "Two", top));

        assertEquals(403, delete(member, top).status());
        assertEquals(204, delete(owner, top).status());

        ApiResponse detail = app.get(owner, "/api/workspaces/" + workspaceId + "/issues/by-key/PLAT-1");
        assertEquals(3, detail.body().get("comments").size());
        assertEquals("", detail.body().get("comments").get(0).get("body").asString());
        assertTrue(detail.body().get("comments").get(0).get("author").isNull());
        assertNotNull(detail.body().get("comments").get(0).get("deletedAt").asString());

        // A deleted comment can neither be edited nor answered.
        assertEquals(404, edit(owner, top, "Back").status());
        assertEquals(404, add(owner, "Late", top).status());
        assertEquals(404, delete(owner, top).status());

        assertEquals(204, delete(member, first).status());
        assertEquals(2, commentCount());

        // The last reply takes the deleted parent with it.
        assertEquals(204, delete(owner, second).status());
        assertEquals(0, commentCount());
        assertEquals(3, auditCount("comment.deleted"));
    }

    @Test
    void aCommentWithoutRepliesIsRemoved() throws Exception {
        String id = id(add(owner, "Alone", null));

        assertEquals(204, delete(owner, id).status());
        assertEquals(0, commentCount());
    }

    @Test
    void anAuthorWhoLostTheRightToCommentMayStillDelete() throws Exception {
        String id = id(add(member, "Mine", null));
        jdbc.update("""
                delete from role_permissions where role_id = (select id from roles where section_id = ? and name = 'Member')
                and permission_id = (select id from permissions where key = 'issue.comment')""", sectionId);

        assertEquals(403, edit(member, id, "Changed").status());
        assertEquals(204, delete(member, id).status());
    }

    @Test
    void theAuditLogHoldsNoValues() throws Exception {
        add(owner, "Secret words", null);

        assertEquals(0, jdbc.queryForObject(
                "select count(*) from section_audit_log where section_id = ? and action like 'comment.%' and (old_value is not null or new_value is not null or field is not null)",
                Integer.class, sectionId));
    }

    private int commentCount() {
        return jdbc.queryForObject("select count(*) from issue_comments where issue_id = ?::uuid", Integer.class, issueId);
    }

    private int auditCount(String action) {
        return jdbc.queryForObject("select count(*) from section_audit_log where section_id = ? and action = ?",
                Integer.class, sectionId, action);
    }

    private String commentsUrl() {
        return commentsUrl(issueId);
    }

    private String commentsUrl(String forIssue) {
        return "/api/workspaces/" + workspaceId + "/sections/" + sectionId + "/issues/" + forIssue + "/comments";
    }

    private static Map<String, Object> body(String text, String parent) {
        Map<String, Object> body = new HashMap<>();
        body.put("body", text);
        body.put("parentCommentId", parent);

        return body;
    }

    private ApiResponse add(TestPerson person, String text, String parent) throws Exception {
        return app.send(HttpMethod.POST, person, commentsUrl(), body(text, parent));
    }

    private ApiResponse edit(TestPerson person, String commentId, String text) throws Exception {
        return app.send(HttpMethod.PATCH, person, commentsUrl() + "/" + commentId, body(text, null));
    }

    private ApiResponse delete(TestPerson person, String commentId) throws Exception {
        return app.send(HttpMethod.DELETE, person, commentsUrl() + "/" + commentId, null);
    }

    private static String id(ApiResponse response) {
        return response.body().get("id").asString();
    }
}
