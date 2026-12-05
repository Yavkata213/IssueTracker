package me.yavor.issuetracker.utils.accounts;

import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.springframework.http.HttpMethod;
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
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * What the integration tests of workspace features need: people who can sign in, workspaces, memberships
 * and calls to the API. Create it in a {@code @BeforeEach} from the beans of the test.
 */
public class TestApp {
    public static final String PASSWORD = "Correct-Horse-2026";

    private final MockMvc mvc;
    private final JsonMapper json;
    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public TestApp(MockMvc mvc, JsonMapper json, JdbcTemplate jdbc, UserRepository userRepository,
                   PasswordEncoder passwordEncoder) {
        this.mvc = mvc;
        this.json = json;
        this.jdbc = jdbc;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    // ---- people and workspaces ------------------------------------------

    /** A confirmed account that is signed in. */
    public TestPerson newPerson(String displayName) throws Exception {
        User user = new User();
        user.setEmail(UUID.randomUUID() + "@example.test");
        user.setDisplayName(displayName);
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setEmailVerifiedAt(DateUtils.now());
        UUID id = userRepository.saveAndFlush(user).getId();

        ApiResponse signedIn = send(HttpMethod.POST, null, "/api/auth/sign-in",
                Map.of("email", user.getEmail(), "password", PASSWORD));
        assertEquals(200, signedIn.status());

        return new TestPerson(id, signedIn.body().get("accessToken").asString());
    }

    /** A workspace owned by the person; returns its id. */
    public UUID createWorkspace(TestPerson owner) throws Exception {
        String slug = "ws-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        ApiResponse created = send(HttpMethod.POST, owner, "/api/workspaces", Map.of("name", "Test workspace", "slug", slug));
        assertEquals(201, created.status());

        return UUID.fromString(created.body().get("id").asString());
    }

    public void addMember(UUID workspaceId, TestPerson person, String roleName, String status) {
        addMember(workspaceId, person.id(), roleName, status);
    }

    /** An account without a sign-in, only there to be listed. Returns its id. */
    public UUID addPlainMember(UUID workspaceId, String displayName, String roleName, String status) {
        UUID id = jdbc.queryForObject("""
                insert into users (email, display_name, password_hash) values (?, ?, 'unused') returning id""",
                UUID.class, UUID.randomUUID() + "@example.test", displayName);
        addMember(workspaceId, id, roleName, status);

        return id;
    }

    private void addMember(UUID workspaceId, UUID userId, String roleName, String status) {
        jdbc.update("""
                insert into workspace_members (workspace_id, user_id, role_id, status)
                select ?, ?, r.id, cast(? as member_status) from roles r where r.workspace_id = ? and r.name = ? and r.section_id is null""",
                workspaceId, userId, status, workspaceId, roleName);
    }

    public UUID roleId(UUID workspaceId, String roleName) {
        return jdbc.queryForObject("select id from roles where workspace_id = ? and name = ? and section_id is null", UUID.class,
                workspaceId, roleName);
    }

    /** Makes the workspace role grant one more permission, as an admin would in the role editor. */
    public void grant(UUID workspaceId, String roleName, String permissionKey) {
        jdbc.update("""
                insert into role_permissions (role_id, permission_id)
                select r.id, p.id from roles r, permissions p
                where r.workspace_id = ? and r.name = ? and r.section_id is null and p.key = ?""", workspaceId, roleName, permissionKey);
    }

    // ---- calls ----------------------------------------------------------

    /** Sends the request as the person; null sends it without a token. {@code body} is written as JSON unless null. */
    public ApiResponse send(HttpMethod method, TestPerson person, String url, Object body) throws Exception {
        MockHttpServletRequestBuilder builder = request(method, url);

        if (person != null) {
            builder.header("Authorization", person.bearer());
        }

        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }

        MvcResult result = mvc.perform(builder).andReturn();
        String content = result.getResponse().getContentAsString();

        JsonNode responseBody = content.isEmpty()
                ? null
                : json.readTree(content);
        return new ApiResponse(result.getResponse().getStatus(), responseBody);
    }

    public ApiResponse get(TestPerson person, String url) throws Exception {
        return send(HttpMethod.GET, person, url, null);
    }

    /** Starts all requests together and waits for every answer. */
    public static List<ApiResponse> inParallel(List<Callable<ApiResponse>> requests) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(requests.size());

        try {
            List<ApiResponse> results = new ArrayList<>();

            for (Future<ApiResponse> future : pool.invokeAll(requests)) {
                results.add(future.get());
            }

            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    /** Fails unless the response is a 400 VALIDATION error about the field. */
    public static void assertRefusedOn(String field, ApiResponse response) {
        assertEquals(400, response.status(), String.valueOf(response.body()));
        assertEquals("VALIDATION", response.code());
        assertEquals(field, response.field());
    }

    /** The values of a JSON array: each element as text, or (with {@code field}) that field of each element. */
    public static List<String> texts(JsonNode array, String field) {
        return StreamSupport.stream(array.spliterator(), false)
                .map(element -> {
                    JsonNode value = field == null
                            ? element
                            : element.get(field);
                    return value.asString();
                })
                .toList();
    }
}
