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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** The version history of a description: saving, reading, restoring, keeping pictures and the retention. */
@SpringBootTest
@AutoConfigureMockMvc
class IssueVersionFlowTest {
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
    @Autowired
    private IssueVersionScheduler scheduler;
    @Autowired
    private IssueVersionStore store;

    private TestApp app;
    private TestPerson owner;
    private UUID workspaceId;
    private UUID sectionId;
    private UUID issueId;

    @BeforeEach
    void setUp() throws Exception {
        app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        owner = app.newPerson("Olivia Owner");
        workspaceId = app.createWorkspace(owner);

        ApiResponse section = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Platform", "key", "PLAT", "icon", "folder", "description", ""));
        sectionId = UUID.fromString(section.body().get("id").asString());

        ApiResponse status = app.send(HttpMethod.POST, owner, sectionUrl() + "/statuses",
                Map.of("name", "To do", "color", "#112233"));
        ApiResponse issue = app.send(HttpMethod.POST, owner, sectionUrl() + "/issues",
                Map.of("statusId", status.body().get("id").asString(), "title", "History"));
        issueId = UUID.fromString(issue.body().get("id").asString());
    }

    @Test
    void aVersionIsSavedWhenTheLastPersonLeavesAndNotAgainForTheSameText() throws Exception {
        write("First text");
        scheduler.changed(workspaceId, issueId, owner.id());
        scheduler.closed(issueId);
        scheduler.changed(workspaceId, issueId, owner.id());
        scheduler.closed(issueId);

        JsonNode page = versions().body();

        assertEquals(1, page.get("versions").size());
        JsonNode version = page.get("versions").get(0);
        assertEquals("CLOSED", version.get("source").asString());
        assertEquals("Olivia Owner", version.get("createdBy").get("displayName").asString());
        assertFalse(version.get("createdBy").has("email"));
        assertTrue(page.get("nextBefore").isNull());
    }

    @Test
    void aVersionCarriesTheTextAsItWas() throws Exception {
        write("First text");
        scheduler.changed(workspaceId, issueId, owner.id());
        scheduler.closed(issueId);
        write("Second text");

        String versionId = versions().body().get("versions").get(0).get("id").asString();
        JsonNode version = app.get(owner, versionsUrl() + "/" + versionId).body();

        assertEquals("First text", version.get("content").get("content").get(0).get("content").get(0).get("text").asString());
    }

    @Test
    void theHistoryIsPagedNewestFirst() throws Exception {
        for (String text : List.of("One", "Two", "Three")) {
            write(text);
            scheduler.changed(workspaceId, issueId, owner.id());
            scheduler.closed(issueId);
        }

        JsonNode first = app.get(owner, versionsUrl() + "?limit=2").body();
        assertEquals(2, first.get("versions").size());
        String before = first.get("nextBefore").asString();

        JsonNode second = app.get(owner, versionsUrl() + "?limit=2&before=" + before).body();

        assertEquals(1, second.get("versions").size());
        assertTrue(second.get("nextBefore").isNull());
        assertEquals("Three", textOf(app.get(owner, versionsUrl() + "/" + first.get("versions").get(0).get("id").asString())
                .body().get("content")));
        assertEquals("One", textOf(app.get(owner, versionsUrl() + "/" + second.get("versions").get(0).get("id").asString())
                .body().get("content")));
    }

    @Test
    void restoringBringsBackTheOldTextKeepsTheCurrentOneAsAVersionAndIsAudited() throws Exception {
        write("Old text");
        scheduler.changed(workspaceId, issueId, owner.id());
        scheduler.closed(issueId);
        write("Newer text");
        jdbc.update("insert into issue_doc_updates (workspace_id, issue_id, content) values (?, ?, ?)", workspaceId, issueId,
                new byte[]{1, 2, 3});
        String oldId = versions().body().get("versions").get(0).get("id").asString();

        ApiResponse restore = app.send(HttpMethod.POST, owner, versionsUrl() + "/" + oldId + "/restore", null);

        assertEquals(204, restore.status());
        assertEquals("Old text", textOf(description()));
        assertEquals(0, jdbc.queryForObject("select count(*) from issue_doc_updates where issue_id = ?", Integer.class, issueId));

        JsonNode page = versions().body();
        assertEquals(2, page.get("versions").size());
        assertEquals("BEFORE_RESTORE", page.get("versions").get(0).get("source").asString());
        assertEquals("Newer text", textOf(app.get(owner, versionsUrl() + "/" + page.get("versions").get(0).get("id").asString())
                .body().get("content")));
        assertEquals(1, jdbc.queryForObject("select count(*) from section_audit_log where section_id = ? and action = ?",
                Integer.class, sectionId, "issue.description_restored"));
    }

    @Test
    void aPersonWhoCannotEditMayReadButNotRestore() throws Exception {
        write("Old text");
        scheduler.changed(workspaceId, issueId, owner.id());
        scheduler.closed(issueId);
        String versionId = versions().body().get("versions").get(0).get("id").asString();

        TestPerson reader = app.newPerson("Vera Viewer");
        app.addMember(workspaceId, reader, "Member", "ACTIVE");

        assertEquals(200, app.get(reader, versionsUrl()).status());
        assertEquals(200, app.get(reader, versionsUrl() + "/" + versionId).status());
        assertEquals(403, app.send(HttpMethod.POST, reader, versionsUrl() + "/" + versionId + "/restore", null).status());
    }

    @Test
    void aStrangerAndAnUnknownVersionAreNotFound() throws Exception {
        write("Old text");
        scheduler.changed(workspaceId, issueId, owner.id());
        scheduler.closed(issueId);
        String versionId = versions().body().get("versions").get(0).get("id").asString();

        TestPerson stranger = app.newPerson("Sam Stranger");
        app.createWorkspace(stranger);

        assertEquals(404, app.get(stranger, versionsUrl()).status());
        assertEquals(404, app.get(owner, versionsUrl() + "/" + UUID.randomUUID()).status());
        assertEquals(404, app.send(HttpMethod.POST, owner, versionsUrl() + "/" + UUID.randomUUID() + "/restore", null).status());
        assertEquals(401, app.get(null, versionsUrl()).status());
        assertTrue(versionId.length() > 0);
    }

    @Test
    void aPictureThatAKeptVersionShowsIsNotDeletedWhenTheDescriptionDropsIt() throws Exception {
        String picture = upload();
        patch(Map.of("description", Map.of("type", "doc", "content", List.of(
                Map.of("type", "image", "attrs", Map.of("attachmentId", picture, "alt", "")),
                Map.of("type", "paragraph")))));
        scheduler.changed(workspaceId, issueId, owner.id());
        scheduler.closed(issueId);
        jdbc.update("update attachments set created_at = created_at - interval '1 hour' where id = ?::uuid", picture);

        write("No picture any more");

        assertEquals(1, jdbc.queryForObject("select count(*) from attachments where id = ?::uuid", Integer.class, picture));

        // Once the versions are gone the next save frees it.
        jdbc.update("delete from issue_description_versions");
        write("Still no picture");

        assertEquals(0, jdbc.queryForObject("select count(*) from attachments where id = ?::uuid", Integer.class, picture));
    }

    @Test
    void versionsOlderThanTheRetentionAreDeleted() throws Exception {
        write("Old text");
        scheduler.changed(workspaceId, issueId, owner.id());
        scheduler.closed(issueId);
        write("Newer text");
        scheduler.changed(workspaceId, issueId, owner.id());
        scheduler.closed(issueId);
        jdbc.update("update issue_description_versions set created_at = created_at - interval '100 days' "
                + "where id = (select id from issue_description_versions where issue_id = ? order by created_at limit 1)", issueId);

        store.deleteOlderThan(Duration.ofDays(90));

        assertEquals(1, jdbc.queryForObject("select count(*) from issue_description_versions where issue_id = ?", Integer.class,
                issueId));
        assertEquals(1, versions().body().get("versions").size());
    }

    @Test
    void anEmptyDescriptionIsNotSavedAsAVersion() throws Exception {
        scheduler.changed(workspaceId, issueId, owner.id());
        scheduler.closed(issueId);

        assertEquals(0, versions().body().get("versions").size());
    }

    // ---- helpers ---------------------------------------------------------

    private void write(String text) throws Exception {
        assertEquals(200, patch(Map.of("description", Map.of("type", "doc", "content", List.of(
                Map.of("type", "paragraph", "content", List.of(Map.of("type", "text", "text", text))))))).status());
    }

    private ApiResponse patch(Map<String, Object> body) throws Exception {
        return app.send(HttpMethod.PATCH, owner, sectionUrl() + "/issues/" + issueId, new HashMap<>(body));
    }

    private ApiResponse versions() throws Exception {
        return app.get(owner, versionsUrl());
    }

    private JsonNode description() throws Exception {
        return app.get(owner, "/api/workspaces/" + workspaceId + "/issues/by-key/PLAT-1").body().get("issue").get("description");
    }

    private static String textOf(JsonNode doc) {
        return doc.get("content").get(0).get("content").get(0).get("text").asString();
    }

    private String upload() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", out);

        MockMultipartHttpServletRequestBuilder request = multipart(sectionUrl() + "/issues/" + issueId + "/attachments")
                .file(new MockMultipartFile("file", "shot.png", "image/png", out.toByteArray()))
                .param("inline", "true")
                .header("Authorization", owner.bearer());
        MvcResult result = mvc.perform(request).andReturn();

        return json.readTree(result.getResponse().getContentAsString()).get("id").asString();
    }

    private String versionsUrl() {
        return sectionUrl() + "/issues/" + issueId + "/description-versions";
    }

    private String sectionUrl() {
        return "/api/workspaces/" + workspaceId + "/sections/" + sectionId;
    }
}
