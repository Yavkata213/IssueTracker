package me.yavor.issuetracker.data.services.attachment;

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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static me.yavor.issuetracker.utils.accounts.TestApp.assertRefusedOn;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** Files and pictures of an issue: uploading, listing, downloading, deleting and the pictures of the description. */
@SpringBootTest
@AutoConfigureMockMvc
class AttachmentFlowTest {
    private static final byte[] PDF = "%PDF-1.4\n% a test file\n".getBytes(StandardCharsets.US_ASCII);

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
    private String issueId;
    private byte[] png;

    @BeforeEach
    void setUp() throws Exception {
        app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        owner = app.newPerson("Olivia Owner");
        workspaceId = app.createWorkspace(owner);
        png = picture(1, 1);

        ApiResponse section = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Platform", "key", "PLAT", "icon", "folder", "description", ""));
        assertEquals(201, section.status());
        sectionId = UUID.fromString(section.body().get("id").asString());

        ApiResponse status = app.send(HttpMethod.POST, owner, sectionUrl() + "/statuses",
                Map.of("name", "To do", "color", "#112233"));
        ApiResponse issue = app.send(HttpMethod.POST, owner, sectionUrl() + "/issues",
                Map.of("statusId", status.body().get("id").asString(), "title", "Has files"));
        assertEquals(201, issue.status());
        issueId = issue.body().get("id").asString();
    }

    @Test
    void aFileAndAPictureAreUploadedListedAndDownloaded() throws Exception {
        ApiResponse file = upload(owner, issueId, "secret-plan.pdf", "application/pdf", PDF, false);
        ApiResponse picture = upload(owner, issueId, "shot.png", "image/png", png, true);

        assertEquals(201, file.status(), String.valueOf(file.body()));
        assertEquals("secret-plan.pdf", file.body().get("fileName").asString());
        assertEquals("application/pdf", file.body().get("contentType").asString());
        assertEquals(PDF.length, file.body().get("sizeBytes").asInt());
        assertFalse(file.body().get("isInline").asBoolean());
        assertEquals(owner.id().toString(), file.body().get("uploadedBy").asString());
        assertTrue(picture.body().get("isInline").asBoolean());
        assertEquals(attachmentsUrl(issueId) + "/" + file.body().get("id").asString() + "/content",
                file.body().get("downloadUrl").asString());

        JsonNode detail = app.get(owner, "/api/workspaces/" + workspaceId + "/issues/by-key/PLAT-1").body();
        assertEquals(2, detail.get("attachments").size());
        assertEquals(file.body().get("id").asString(), detail.get("attachments").get(0).get("id").asString());

        MockHttpServletResponse download = download(owner, issueId, file.body().get("id").asString());
        assertEquals(200, download.getStatus());
        assertArrayEquals(PDF, download.getContentAsByteArray());
        assertEquals("application/pdf", download.getContentType());
        assertTrue(download.getHeader("Content-Disposition").startsWith("attachment"));
        assertTrue(download.getHeader("Content-Disposition").contains("secret-plan.pdf"));
        assertEquals("nosniff", download.getHeader("X-Content-Type-Options"));
        assertTrue(download.getHeader("Content-Security-Policy").contains("sandbox"));
        assertTrue(download.getHeader("Cache-Control").contains("private"));

        MockHttpServletResponse shown = download(owner, issueId, picture.body().get("id").asString());
        assertArrayEquals(png, shown.getContentAsByteArray());
        assertTrue(shown.getHeader("Content-Disposition").startsWith("inline"));
    }

    @Test
    void uploadsAreAuditedWithoutTheFileName() throws Exception {
        ApiResponse file = upload(owner, issueId, "secret-plan.pdf", "application/pdf", PDF, false);
        String id = file.body().get("id").asString();

        assertEquals(204, delete(owner, issueId, id));

        assertEquals(1, auditCount("attachment.added"));
        assertEquals(1, auditCount("attachment.deleted"));
        assertEquals(0, jdbc.queryForObject("""
                select count(*) from section_audit_log
                where section_id = ? and (new_value::text like '%secret-plan%' or old_value::text like '%secret-plan%')""",
                Integer.class, sectionId));
        assertEquals(issueId, jdbc.queryForObject(
                "select entity_id::text from section_audit_log where section_id = ? and action = 'attachment.added'",
                String.class, sectionId));
    }

    @Test
    void filesThatAreNotWhatTheySayAreRefused() throws Exception {
        assertRefusedOn("file", upload(owner, issueId, "logo.svg", "image/svg+xml", "<svg/>".getBytes(), false));
        assertRefusedOn("file", upload(owner, issueId, "page.html", "text/html", "<html></html>".getBytes(), false));
        assertRefusedOn("file", upload(owner, issueId, "run.exe", "application/octet-stream", new byte[]{'M', 'Z', 1}, false));
        // The bytes decide, not the name or the reported type.
        assertRefusedOn("file", upload(owner, issueId, "fake.pdf", "application/pdf", png, false));
        assertRefusedOn("file", upload(owner, issueId, "fake.png", "image/png", PDF, false));
        assertRefusedOn("file", upload(owner, issueId, "fake.txt", "text/plain", png, false));
        assertRefusedOn("file", upload(owner, issueId, "fake.zip", "application/zip", PDF, false));
        assertRefusedOn("file", upload(owner, issueId, "empty.txt", "text/plain", new byte[0], false));
        assertRefusedOn("file", upload(owner, issueId, "huge.txt", "text/plain", new byte[10 * 1024 * 1024 + 1], false));
        assertRefusedOn("file", upload(owner, issueId, "  ", "application/pdf", PDF, false));
        // Only images go into the text.
        assertRefusedOn("file", upload(owner, issueId, "doc.pdf", "application/pdf", PDF, true));

        assertEquals(0, jdbc.queryForObject("select count(*) from attachments where issue_id = ?::uuid", Integer.class, issueId));
    }

    @Test
    void textZipAndOfficeFilesAreAccepted() throws Exception {
        byte[] zip = {'P', 'K', 3, 4, 0, 0};
        byte[] old = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1, 0};

        assertEquals(201, upload(owner, issueId, "notes.txt", "text/plain; charset=utf-8", "héllo\nworld".getBytes(StandardCharsets.UTF_8), false).status());
        assertEquals(201, upload(owner, issueId, "data.csv", "text/csv", "a,b\n1,2\n".getBytes(), false).status());
        assertEquals(201, upload(owner, issueId, "a.zip", "application/zip", zip, false).status());
        assertEquals(201, upload(owner, issueId, "a.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", zip, false).status());
        assertEquals(201, upload(owner, issueId, "a.xls", "application/vnd.ms-excel", old, false).status());
    }

    @Test
    void theNameIsCleanedOfPathsAndControlCharacters() throws Exception {
        ApiResponse file = upload(owner, issueId, "C:\\Users\\olivia\\..\\evil\u0001.pdf", "application/pdf", PDF, false);

        assertEquals(201, file.status());
        assertEquals("evil.pdf", file.body().get("fileName").asString());
    }

    @Test
    void uploadingNeedsIssueEditAndSeeingTheSection() throws Exception {
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");
        TestPerson stranger = app.newPerson("Sam Stranger");
        ApiResponse file = upload(owner, issueId, "a.pdf", "application/pdf", PDF, false);
        String id = file.body().get("id").asString();

        // A member sees the section and can read the files, but the Member role cannot edit issues.
        assertEquals(403, upload(member, issueId, "b.pdf", "application/pdf", PDF, false).status());
        assertEquals(403, delete(member, issueId, id));
        assertEquals(200, download(member, issueId, id).getStatus());

        // Someone outside the workspace learns nothing.
        assertEquals(404, upload(stranger, issueId, "b.pdf", "application/pdf", PDF, false).status());
        assertEquals(404, delete(stranger, issueId, id));
        assertEquals(404, download(stranger, issueId, id).getStatus());
        assertEquals(401, upload(null, issueId, "b.pdf", "application/pdf", PDF, false).status());
        assertEquals(401, download(null, issueId, id).getStatus());

        assertEquals(1, jdbc.queryForObject("select count(*) from attachments where issue_id = ?::uuid", Integer.class, issueId));
    }

    @Test
    void aFileOfAnotherWorkspaceOrIssueIsNotFound() throws Exception {
        TestPerson other = app.newPerson("Otto Other");
        app.createWorkspace(other);
        ApiResponse file = upload(owner, issueId, "a.pdf", "application/pdf", PDF, false);
        String id = file.body().get("id").asString();

        // The ids of the first workspace used by the owner of another one.
        assertEquals(404, download(other, issueId, id).getStatus());
        assertEquals(404, upload(other, issueId, "b.pdf", "application/pdf", PDF, false).status());

        // The own workspace and section, but a file of another issue.
        ApiResponse second = app.send(HttpMethod.POST, owner, sectionUrl() + "/issues", Map.of("statusId",
                jdbc.queryForObject("select id::text from statuses where section_id = ?", String.class, sectionId),
                "title", "Second"));
        String secondId = second.body().get("id").asString();

        assertEquals(404, download(owner, secondId, id).getStatus());
        assertEquals(404, delete(owner, secondId, id));
        assertEquals(404, download(owner, issueId, UUID.randomUUID().toString()).getStatus());
    }

    @Test
    void deletingAFileRemovesItsBytesButAPictureCannotBeDeletedDirectly() throws Exception {
        String file = upload(owner, issueId, "a.pdf", "application/pdf", PDF, false).body().get("id").asString();
        String picture = upload(owner, issueId, "a.png", "image/png", png, true).body().get("id").asString();

        assertEquals(404, delete(owner, issueId, picture));
        assertEquals(204, delete(owner, issueId, file));

        assertEquals(404, download(owner, issueId, file).getStatus());
        assertEquals(1, jdbc.queryForObject("select count(*) from attachment_data where workspace_id = ?", Integer.class,
                workspaceId));
        assertEquals(404, delete(owner, issueId, file));
    }

    @Test
    void theDescriptionShowsPicturesByAttachmentId() throws Exception {
        String shown = upload(owner, issueId, "a.png", "image/png", png, true).body().get("id").asString();

        ApiResponse saved = patch(issueId, Map.of("description", doc(image(shown, "A screenshot"))));

        assertEquals(200, saved.status(), String.valueOf(saved.body()));
        JsonNode node = saved.body().get("issue").get("description").get("content").get(1);
        assertEquals("image", node.get("type").asString());
        assertEquals(shown, node.get("attrs").get("attachmentId").asString());
        assertEquals("A screenshot", node.get("attrs").get("alt").asString());
        assertFalse(node.get("attrs").has("src"));
    }

    @Test
    void badPicturesInTheDescriptionAreRefused() throws Exception {
        String shown = upload(owner, issueId, "a.png", "image/png", png, true).body().get("id").asString();
        String card = upload(owner, issueId, "a.pdf", "application/pdf", PDF, false).body().get("id").asString();
        String otherIssue = app.send(HttpMethod.POST, owner, sectionUrl() + "/issues", Map.of("statusId",
                jdbc.queryForObject("select id::text from statuses where section_id = ?", String.class, sectionId),
                "title", "Other")).body().get("id").asString();
        String foreign = upload(owner, otherIssue, "b.png", "image/png", png, true).body().get("id").asString();

        assertRefusedOn("description", patch(issueId, Map.of("description", doc(image(UUID.randomUUID().toString(), "")))));
        // A file card is not a picture, and a picture of another issue is not this issue's.
        assertRefusedOn("description", patch(issueId, Map.of("description", doc(image(card, "")))));
        assertRefusedOn("description", patch(issueId, Map.of("description", doc(image(foreign, "")))));
        assertRefusedOn("description", patch(issueId, Map.of("description", doc(image("not-a-uuid", "")))));
        assertRefusedOn("description", patch(issueId, Map.of("description", doc(image("1-1-1-1-1", "")))));
        // A picture never carries a URL or anything else.
        assertRefusedOn("description", patch(issueId, Map.of("description", doc(Map.of("type", "image", "attrs",
                Map.of("attachmentId", shown, "src", "https://evil.example/x.png"))))));
        assertRefusedOn("description", patch(issueId, Map.of("description", doc(Map.of("type", "image", "attrs",
                Map.of("attachmentId", shown, "title", "x"))))));
        assertRefusedOn("description", patch(issueId, Map.of("description", doc(Map.of("type", "image")))));
        assertRefusedOn("description", patch(issueId, Map.of("description", doc(image(shown, "x".repeat(256))))));

        assertEquals(1, jdbc.queryForObject("select count(*) from attachments where issue_id = ?::uuid and is_inline",
                Integer.class, issueId));
    }

    @Test
    void savingTheDescriptionDeletesOldPicturesItNoLongerShows() throws Exception {
        String kept = upload(owner, issueId, "kept.png", "image/png", png, true).body().get("id").asString();
        String dropped = upload(owner, issueId, "dropped.png", "image/png", png, true).body().get("id").asString();
        String fresh = upload(owner, issueId, "fresh.png", "image/png", png, true).body().get("id").asString();
        String card = upload(owner, issueId, "card.pdf", "application/pdf", PDF, false).body().get("id").asString();
        age(kept);
        age(dropped);
        age(card);

        assertEquals(200, patch(issueId, Map.of("description", doc(image(kept, "")))).status());

        // The old picture that is not shown is gone, the shown one stays, and so does the one that is still new
        // (it may be on its way into a description that is saved a moment later) and the file card.
        assertTrue(exists(kept));
        assertFalse(exists(dropped));
        assertTrue(exists(fresh));
        assertTrue(exists(card));
        assertEquals(0, jdbc.queryForObject("select count(*) from attachment_data where attachment_id = ?::uuid",
                Integer.class, dropped));

        // Clearing the description frees the pictures it showed.
        Map<String, Object> clear = new HashMap<>();
        clear.put("description", null);
        assertEquals(200, patch(issueId, clear).status());

        assertFalse(exists(kept));
        assertTrue(exists(fresh));
        assertTrue(exists(card));
    }

    @Test
    void changingOtherFieldsLeavesThePicturesAlone() throws Exception {
        String unused = upload(owner, issueId, "a.png", "image/png", png, true).body().get("id").asString();
        age(unused);

        assertEquals(200, patch(issueId, Map.of("title", "Renamed")).status());

        assertTrue(exists(unused));
    }

    // ---- helpers ---------------------------------------------------------

    private ApiResponse upload(TestPerson person, String issue, String name, String type, byte[] bytes, boolean inline)
            throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart(attachmentsUrl(issue))
                .file(new MockMultipartFile("file", name, type, bytes))
                .param("inline", String.valueOf(inline));

        if (person != null) {
            request.header("Authorization", person.bearer());
        }

        MvcResult result = mvc.perform(request).andReturn();
        String content = result.getResponse().getContentAsString();

        return new ApiResponse(result.getResponse().getStatus(), content.isEmpty()
                ? null
                : json.readTree(content));
    }

    private int delete(TestPerson person, String issue, String attachmentId) throws Exception {
        return app.send(HttpMethod.DELETE, person, attachmentsUrl(issue) + "/" + attachmentId, null).status();
    }

    private MockHttpServletResponse download(TestPerson person, String issue, String attachmentId) throws Exception {
        MockHttpServletRequestBuilder request = get(attachmentsUrl(issue) + "/" + attachmentId + "/content");

        if (person != null) {
            request.header("Authorization", person.bearer());
        }

        return mvc.perform(request).andReturn().getResponse();
    }

    private ApiResponse patch(String issue, Map<String, Object> body) throws Exception {
        return app.send(HttpMethod.PATCH, owner, sectionUrl() + "/issues/" + issue, body);
    }

    private int auditCount(String action) {
        return jdbc.queryForObject("select count(*) from section_audit_log where section_id = ? and action = ?",
                Integer.class, sectionId, action);
    }

    private boolean exists(String attachmentId) {
        return jdbc.queryForObject("select count(*) from attachments where id = ?::uuid", Integer.class, attachmentId) == 1;
    }

    /** Makes an attachment look an hour old, so the clean-up of pictures may take it. */
    private void age(String attachmentId) {
        jdbc.update("update attachments set created_at = created_at - interval '1 hour' where id = ?::uuid", attachmentId);
    }

    private String sectionUrl() {
        return "/api/workspaces/" + workspaceId + "/sections/" + sectionId;
    }

    private String attachmentsUrl(String issue) {
        return sectionUrl() + "/issues/" + issue + "/attachments";
    }

    private static Map<String, Object> doc(Map<String, Object> picture) {
        return Map.of("type", "doc", "content", List.of(
                Map.of("type", "paragraph", "content", List.of(Map.of("type", "text", "text", "See below"))),
                picture));
    }

    private static Map<String, Object> image(String attachmentId, String alt) {
        return Map.of("type", "image", "attrs", Map.of("attachmentId", attachmentId, "alt", alt));
    }

    private static byte[] picture(int width, int height) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);

        return out.toByteArray();
    }
}
