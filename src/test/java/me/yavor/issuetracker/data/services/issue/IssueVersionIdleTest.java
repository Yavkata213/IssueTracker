package me.yavor.issuetracker.data.services.issue;

import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.utils.accounts.ApiResponse;
import me.yavor.issuetracker.utils.accounts.TestApp;
import me.yavor.issuetracker.utils.accounts.TestPerson;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A version is saved after the idle time, and not before. Uses a short idle time of its own. */
@SpringBootTest(properties = "app.limits.description-version-idle=1s")
@AutoConfigureMockMvc
class IssueVersionIdleTest {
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

    @Test
    void aVersionIsSavedOnlyOnceNobodyChangedTheTextForTheIdleTime() throws Exception {
        TestApp app = new TestApp(mvc, json, jdbc, userRepository, passwordEncoder);
        TestPerson owner = app.newPerson("Olivia Owner");
        UUID workspaceId = app.createWorkspace(owner);
        String sectionUrl = "/api/workspaces/" + workspaceId + "/sections/";
        ApiResponse section = app.send(HttpMethod.POST, owner, "/api/workspaces/" + workspaceId + "/sections",
                Map.of("name", "Platform", "key", "PLAT", "icon", "folder", "description", ""));
        UUID sectionId = UUID.fromString(section.body().get("id").asString());
        ApiResponse status = app.send(HttpMethod.POST, owner, sectionUrl + sectionId + "/statuses",
                Map.of("name", "To do", "color", "#112233"));
        ApiResponse issue = app.send(HttpMethod.POST, owner, sectionUrl + sectionId + "/issues",
                Map.of("statusId", status.body().get("id").asString(), "title", "Idle"));
        UUID issueId = UUID.fromString(issue.body().get("id").asString());
        app.send(HttpMethod.PATCH, owner, sectionUrl + sectionId + "/issues/" + issueId, Map.of("description",
                Map.of("type", "doc", "content", List.of(Map.of("type", "paragraph", "content",
                        List.of(Map.of("type", "text", "text", "Typed")))))));

        scheduler.changed(workspaceId, issueId, owner.id());
        scheduler.saveIdle();

        assertEquals(0, versions(issueId));

        Thread.sleep(1_200);
        scheduler.saveIdle();

        assertEquals(1, versions(issueId));
        assertEquals("IDLE", jdbc.queryForObject("select source::text from issue_description_versions where issue_id = ?",
                String.class, issueId));
    }

    private long versions(UUID issueId) {
        return jdbc.queryForObject("select count(*) from issue_description_versions where issue_id = ?", Long.class, issueId);
    }
}
