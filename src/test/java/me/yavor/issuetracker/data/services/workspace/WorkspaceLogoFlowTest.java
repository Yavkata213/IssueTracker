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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static me.yavor.issuetracker.utils.accounts.TestApp.assertRefusedOn;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** Uploading, showing and removing the logo of a workspace. */
@SpringBootTest
@AutoConfigureMockMvc
class WorkspaceLogoFlowTest {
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
    private String slug;
    private UUID memberRoleId;

    @BeforeEach
    void setUp() throws Exception {
        app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        owner = app.newPerson("Olivia Owner");
        workspaceId = app.createWorkspace(owner);
        slug = jdbc.queryForObject("select slug from workspaces where id = ?", String.class, workspaceId);
        memberRoleId = app.roleId(workspaceId, "Member");
    }

    @Test
    void aLogoIsUploadedShownInTheListAndServedToMembers() throws Exception {
        byte[] logo = picture(128, 128, "png");

        ApiResponse updated = upload(owner, data(false), "logo.png", logo);

        assertEquals(200, updated.status(), String.valueOf(updated.body()));
        String logoUrl = updated.body().get("logoUrl").asString();
        assertTrue(logoUrl.startsWith("/api/workspaces/" + workspaceId + "/logo?v="), logoUrl);

        ApiResponse list = app.get(owner, "/api/workspaces");
        assertEquals(logoUrl, list.body().get(0).get("logoUrl").asString());

        MockHttpServletResponse served = logo(owner, workspaceId);
        assertEquals(200, served.getStatus());
        assertEquals("image/png", served.getContentType());
        assertArrayEquals(logo, served.getContentAsByteArray());
        assertEquals("nosniff", served.getHeader("X-Content-Type-Options"));
        assertTrue(served.getHeader("Cache-Control").contains("private"));

        assertEquals(1, jdbc.queryForObject(
                "select count(*) from workspace_audit_log where workspace_id = ? and action = 'workspace.updated' and details ->> 'logoChanged' = 'true'",
                Integer.class, workspaceId));
    }

    @Test
    void aNewLogoReplacesTheOldOne() throws Exception {
        ApiResponse first = upload(owner, data(false), "a.png", picture(128, 128, "png"));
        Thread.sleep(5);
        byte[] second = picture(200, 200, "jpg");
        ApiResponse replaced = upload(owner, data(false), "b.jpg", second);

        assertEquals(200, replaced.status(), String.valueOf(replaced.body()));
        assertNotEquals(first.body().get("logoUrl").asString(), replaced.body().get("logoUrl").asString());
        assertEquals(1, jdbc.queryForObject("select count(*) from workspace_logos where workspace_id = ?", Integer.class,
                workspaceId));

        MockHttpServletResponse served = logo(owner, workspaceId);
        assertEquals("image/jpeg", served.getContentType());
        assertArrayEquals(second, served.getContentAsByteArray());
    }

    @Test
    void removingTheLogoDeletesIt() throws Exception {
        upload(owner, data(false), "a.png", picture(128, 128, "png"));

        ApiResponse removed = app.send(HttpMethod.PATCH, owner, workspaceUrl(), data(true));

        assertEquals(200, removed.status());
        assertTrue(removed.body().get("logoUrl").isNull());
        assertEquals(404, logo(owner, workspaceId).getStatus());
        assertEquals(0, jdbc.queryForObject("select count(*) from workspace_logos where workspace_id = ?", Integer.class,
                workspaceId));
    }

    @Test
    void aBadLogoIsRefusedAndTheOldOneStays() throws Exception {
        upload(owner, data(false), "ok.png", picture(128, 128, "png"));

        assertRefusedOn("logo", upload(owner, data(false), "wide.png", picture(256, 128, "png")));
        assertRefusedOn("logo", upload(owner, data(false), "small.png", picture(64, 64, "png")));
        assertRefusedOn("logo", upload(owner, data(false), "big.png", picture(4097, 4097, "png")));
        assertRefusedOn("logo", upload(owner, data(false), "text.png", "not a picture".getBytes()));
        assertRefusedOn("logo", upload(owner, data(false), "empty.png", new byte[0]));
        assertRefusedOn("logo", upload(owner, data(false), "heavy.png", new byte[2 * 1024 * 1024 + 1]));
        assertRefusedOn("logo", upload(owner, data(false), "gif.gif", "GIF89a......".getBytes()));
        // A new logo and "remove" together make no sense.
        assertRefusedOn("logo", upload(owner, data(true), "both.png", picture(128, 128, "png")));

        assertEquals(1, jdbc.queryForObject("select count(*) from workspace_logos where workspace_id = ?", Integer.class,
                workspaceId));
    }

    @Test
    void theNameAndTheLogoAreSavedTogetherOrNotAtAll() throws Exception {
        Map<String, Object> renamed = new HashMap<>(data(false));
        renamed.put("name", "Renamed");

        assertRefusedOn("logo", upload(owner, renamed, "wide.png", picture(256, 128, "png")));

        assertEquals("Test workspace", jdbc.queryForObject("select name from workspaces where id = ?", String.class, workspaceId));

        assertEquals(200, upload(owner, renamed, "ok.png", picture(128, 128, "png")).status());
        assertEquals("Renamed", jdbc.queryForObject("select name from workspaces where id = ?", String.class, workspaceId));
    }

    @Test
    void onlyMembersSeeTheLogoAndOnlyEditorsChangeIt() throws Exception {
        TestPerson member = app.newPerson("Mia Member");
        app.addMember(workspaceId, member, "Member", "ACTIVE");
        TestPerson stranger = app.newPerson("Sam Stranger");
        upload(owner, data(false), "ok.png", picture(128, 128, "png"));

        assertEquals(200, logo(member, workspaceId).getStatus());
        assertEquals(404, logo(stranger, workspaceId).getStatus());
        assertEquals(401, logo(null, workspaceId).getStatus());

        assertEquals(403, upload(member, data(false), "b.png", picture(128, 128, "png")).status());
        assertEquals(404, upload(stranger, data(false), "b.png", picture(128, 128, "png")).status());
        assertEquals(1, jdbc.queryForObject("select count(*) from workspace_logos where workspace_id = ?", Integer.class,
                workspaceId));
    }

    @Test
    void aWorkspaceWithoutALogoHasNone() throws Exception {
        assertEquals(404, logo(owner, workspaceId).getStatus());
        assertTrue(app.get(owner, "/api/workspaces").body().get(0).get("logoUrl").isNull());
    }

    // ---- helpers ---------------------------------------------------------

    private Map<String, Object> data(boolean removeLogo) {
        return Map.of("name", "Test workspace", "slug", slug, "defaultRoleId", memberRoleId.toString(),
                "removeLogo", removeLogo);
    }

    private ApiResponse upload(TestPerson person, Map<String, Object> data, String name, byte[] bytes) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart(HttpMethod.PATCH, workspaceUrl())
                .file(new MockMultipartFile("data", "", "application/json", json.writeValueAsBytes(data)))
                .file(new MockMultipartFile("logo", name, "image/png", bytes));

        if (person != null) {
            request.header("Authorization", person.bearer());
        }

        MvcResult result = mvc.perform(request).andReturn();
        String content = result.getResponse().getContentAsString();

        return new ApiResponse(result.getResponse().getStatus(), content.isEmpty()
                ? null
                : json.readTree(content));
    }

    private MockHttpServletResponse logo(TestPerson person, UUID workspace) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/workspaces/" + workspace + "/logo");

        if (person != null) {
            request.header("Authorization", person.bearer());
        }

        return mvc.perform(request).andReturn().getResponse();
    }

    private String workspaceUrl() {
        return "/api/workspaces/" + workspaceId;
    }

    private static byte[] picture(int width, int height, String format) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, out);

        return out.toByteArray();
    }
}
