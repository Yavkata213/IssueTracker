package me.yavor.issuetracker.auth;

import jakarta.servlet.http.Cookie;
import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.logging.LogCapture;
import me.yavor.issuetracker.utils.threading.LockManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** The account endpoints against a real PostgreSQL database (profile "test"). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AccountFlowTest.CleanDatabase.class)
class AccountFlowTest {
    private static final String PASSWORD = "Correct-Horse-2026";
    private static final Path OUTBOX = Path.of("target/test-outbox");

    /** Every run starts from an empty database with the current migration. */
    @TestConfiguration
    static class CleanDatabase {
        @Bean
        FlywayMigrationStrategy cleanThenMigrate() {
            return flyway -> {
                flyway.clean();
                flyway.migrate();
            };
        }
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private LockManager locks;

    // ---- flows ----------------------------------------------------------

    @Test
    void refusedRequestsAreLoggedWithoutTheirContent() throws Exception {
        // The logger of everything except the "exceptions" logger.
        try (LogCapture log = LogCapture.of("")) {
            assertStatus(400, send(post("/api/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"password\": \"" + PASSWORD)));
            assertFalse(log.await("unreadable body").getMessage().getFormattedMessage().contains(PASSWORD));

            assertStatus(400, send(post("/api/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("password", PASSWORD)))));
            assertFalse(log.await("invalid field email").getMessage().getFormattedMessage().contains(PASSWORD));

            assertStatus(404, send(get("/api/auth/nowhere")));
            log.await("status 404");

            assertStatus(401, send(get("/api/me")));
            log.await("not signed in");
        }
    }

    @Test
    void signUpConfirmSignInRefreshAndSignOut() throws Exception {
        String email = newEmail();
        assertStatus(202, signUp("Nora Test", email, PASSWORD));

        MvcResult unconfirmed = signIn(email, PASSWORD);
        assertStatus(400, unconfirmed);
        assertEquals("emailNotVerified", body(unconfirmed).get("field").asString());

        String link = tokenFrom(email, "verify-email");
        assertTrue(waitForMail(email, "/verify-email/").contains("It works for 24 hours."));
        assertTrue(body(send(get("/api/auth/verify-email/" + link))).get("valid").asBoolean());
        // Looking at the link does not use it up; confirming does.
        assertStatus(204, confirm(link, PASSWORD));
        assertStatus(404, confirm(link, PASSWORD));

        // The email is not case sensitive.
        MvcResult signedIn = signIn("  " + email.toUpperCase() + " ", PASSWORD);
        assertStatus(200, signedIn);
        String access = body(signedIn).get("accessToken").asString();
        assertEquals(900, body(signedIn).get("expiresInSeconds").asInt());
        assertEquals(email, body(signedIn).get("user").get("email").asString());
        assertFalse(signedIn.getResponse().getContentAsString().contains("password"));

        String setCookie = signedIn.getResponse().getHeader("Set-Cookie");
        assertNotNull(setCookie);
        assertTrue(setCookie.contains("HttpOnly"), setCookie);
        assertTrue(setCookie.contains("SameSite=Strict"), setCookie);
        assertTrue(setCookie.contains("Path=/api/auth"), setCookie);
        Cookie first = refreshCookie(signedIn);
        assertFalse(signedIn.getResponse().getContentAsString().contains(first.getValue()));

        MvcResult me = send(get("/api/me").header("Authorization", "Bearer " + access));
        assertStatus(200, me);
        assertEquals("Nora Test", body(me).get("displayName").asString());

        MvcResult anonymous = send(get("/api/me"));
        assertStatus(401, anonymous);
        assertEquals("UNAUTHENTICATED", body(anonymous).get("code").asString());
        String tampered = access.substring(0, access.length() - 4) + (access.endsWith("AAAA") ? "BBBB" : "AAAA");
        assertStatus(401, send(get("/api/me").header("Authorization", "Bearer " + tampered)));

        // A broken token does not block the public endpoints.
        assertStatus(200, send(post("/api/auth/sign-in").header("Authorization", "Bearer nonsense")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD)))));

        MvcResult refreshed = send(post("/api/auth/refresh").cookie(first));
        assertStatus(200, refreshed);
        Cookie second = refreshCookie(refreshed);
        assertNotEquals(first.getValue(), second.getValue());

        // The first token comes back: the whole session ends, including the newer token.
        assertStatus(401, send(post("/api/auth/refresh").cookie(first)));
        assertStatus(401, send(post("/api/auth/refresh").cookie(second)));
        assertStatus(401, send(post("/api/auth/refresh")));

        Cookie fresh = refreshCookie(signIn(email, PASSWORD));
        MvcResult signedOut = send(post("/api/auth/sign-out").cookie(fresh));
        assertStatus(204, signedOut);
        assertTrue(signedOut.getResponse().getHeader("Set-Cookie").contains("Max-Age=0"));
        assertStatus(401, send(post("/api/auth/refresh").cookie(fresh)));
        assertStatus(204, send(post("/api/auth/sign-out")));
    }

    @Test
    void answersDoNotRevealWhichEmailsExist() throws Exception {
        String email = confirmedAccount();

        MvcResult again = signUp("Someone Else", email, "Another-Pass-2026");
        assertStatus(202, again);
        assertTrue(waitForMail(email, "You already have an account").contains("/sign-in"));
        // The existing account keeps its password.
        assertStatus(200, signIn(email, PASSWORD));

        String unknown = newEmail();
        assertStatus(202, sendJson("/api/auth/password-reset", Map.of("email", unknown)));
        assertStatus(202, sendJson("/api/auth/verify-email/resend", Map.of("email", unknown)));
        Thread.sleep(300);
        assertTrue(mailsTo(unknown).isEmpty());
    }

    @Test
    void anUnconfirmedAccountCanAskForTheLinkAgain() throws Exception {
        String email = newEmail();
        assertStatus(202, signUp("Nora Test", email, PASSWORD));
        String first = tokenFrom(email, "verify-email");

        assertStatus(202, sendJson("/api/auth/verify-email/resend", Map.of("email", email)));
        String second = newTokenFrom(email, "verify-email", first);

        // Only the newest link works.
        assertStatus(404, confirm(first, PASSWORD));
        assertStatus(204, confirm(second, PASSWORD));
    }

    @Test
    void fiveWrongPasswordsLockTheEmail() throws Exception {
        for (String email : List.of(confirmedAccount(), newEmail())) {
            for (int attempt = 0; attempt < 5; attempt++) {
                MvcResult wrong = signIn(email, "wrong-password-1");
                assertStatus(400, wrong);
                assertEquals("Email or password is wrong.", body(wrong).get("message").asString());
            }
            MvcResult locked = signIn(email, PASSWORD);
            assertStatus(429, locked);
            assertEquals("Too many attempts. Try again in 15 minutes.", body(locked).get("message").asString());
        }
    }

    @Test
    void passwordResetSetsANewPasswordAndEndsSessions() throws Exception {
        String email = confirmedAccount();
        Cookie session = refreshCookie(signIn(email, PASSWORD));
        for (int attempt = 0; attempt < 6; attempt++) {
            signIn(email, "wrong-password-1");
        }

        assertStatus(202, sendJson("/api/auth/password-reset", Map.of("email", email)));
        String link = tokenFrom(email, "reset-password");
        assertTrue(waitForMail(email, "/reset-password/").contains("It works for 1 hour."));
        assertTrue(body(send(get("/api/auth/password-reset/" + link))).get("valid").asBoolean());

        MvcResult weak = sendJson("/api/auth/password-reset/" + link, Map.of("password", "short"));
        assertStatus(400, weak);
        assertEquals("password", body(weak).get("field").asString());

        String newPassword = "Brand-New-Secret-2026";
        assertStatus(204, sendJson("/api/auth/password-reset/" + link, Map.of("password", newPassword)));
        assertStatus(404, sendJson("/api/auth/password-reset/" + link, Map.of("password", newPassword)));
        assertFalse(body(send(get("/api/auth/password-reset/" + link))).get("valid").asBoolean());

        assertStatus(401, send(post("/api/auth/refresh").cookie(session)));
        // The reset lifted the lock.
        assertStatus(400, signIn(email, PASSWORD));
        assertStatus(200, signIn(email, newPassword));
    }

    @Test
    void invalidInputNamesTheField() throws Exception {
        assertField("password", signUp("Nora Test", newEmail(), "short"));
        assertField("password", signUp("Nora Test", newEmail(), "x".repeat(80)));
        assertField("email", signUp("Nora Test", "not-an-email", PASSWORD));
        assertField("displayName", signUp("   ", newEmail(), PASSWORD));
        assertField("email", sendJson("/api/auth/password-reset", Map.of("email", "nope")));

        MvcResult broken = send(post("/api/auth/sign-in").contentType(MediaType.APPLICATION_JSON).content("{"));
        assertStatus(400, broken);
        assertEquals("VALIDATION", body(broken).get("code").asString());
        assertStatus(400, sendJson("/api/auth/sign-in", Map.of()));
    }

    @Test
    void secretsAreStoredHashedAndTimesInUtc() throws Exception {
        String email = newEmail();
        assertStatus(202, signUp("Nora Test", email, PASSWORD));
        String link = tokenFrom(email, "verify-email");

        Map<String, Object> user = jdbc.queryForMap("select password_hash, created_at from users where email = ?::citext", email);
        assertTrue(((String) user.get("password_hash")).startsWith("$2"));
        LocalDateTime created = ((Timestamp) user.get("created_at")).toLocalDateTime();
        assertTrue(Duration.between(created, DateUtils.now()).abs().toMinutes() < 2,
                "created_at should be UTC but was " + created + " while UTC is " + DateUtils.now());

        Integer plain = jdbc.queryForObject("select count(*) from account_tokens where token_hash = ?", Integer.class, link);
        assertEquals(0, plain);
        // The database default and the application agree on the expiry being 24 hours from now.
        Integer open = jdbc.queryForObject("""
                select count(*) from account_tokens t join users u on u.id = t.user_id
                where u.email = ?::citext
                  and t.expires_at between (now() at time zone 'utc') + interval '23 hours'
                                       and (now() at time zone 'utc') + interval '25 hours'""", Integer.class, email);
        assertEquals(1, open);
    }

    @Test
    void someoneWhoRegistersAnotherPersonsAddressCannotGetItConfirmed() throws Exception {
        String email = newEmail();
        String attackersPassword = "Attacker-Pass-2026";
        assertStatus(202, signUp("Mallory", email, attackersPassword));
        String first = tokenFrom(email, "verify-email");
        // The owner signs up too and gets a new link, but the account keeps the first password.
        assertStatus(202, signUp("Nora Test", email, PASSWORD));
        String second = newTokenFrom(email, "verify-email", first);

        assertField("password", confirm(second, PASSWORD));
        assertStatus(400, send(post("/api/auth/verify-email/" + second)));
        assertEquals("emailNotVerified", body(signIn(email, attackersPassword)).get("field").asString());

        // "Forgot password" gives the account to the owner of the mailbox.
        assertStatus(202, sendJson("/api/auth/password-reset", Map.of("email", email)));
        String reset = tokenFrom(email, "reset-password");
        assertStatus(204, sendJson("/api/auth/password-reset/" + reset, Map.of("password", PASSWORD)));
        assertStatus(200, signIn(email, PASSWORD));
        assertStatus(400, signIn(email, attackersPassword));
    }

    @Test
    void wrongPasswordsOnTheConfirmationPageLockTheEmail() throws Exception {
        String email = newEmail();
        assertStatus(202, signUp("Nora Test", email, PASSWORD));
        String link = tokenFrom(email, "verify-email");

        assertField("password", confirm(link, ""));
        for (int attempt = 0; attempt < 5; attempt++) {
            assertField("password", confirm(link, "wrong-password-1"));
        }
        assertStatus(429, confirm(link, PASSWORD));
        assertStatus(429, signIn(email, PASSWORD));
        // A refused attempt does not use the link up.
        assertTrue(body(send(get("/api/auth/verify-email/" + link))).get("valid").asBoolean());
    }

    @Test
    void requestsForOneAccountWaitForItsLock() throws Exception {
        String email = confirmedAccount();
        Cookie session = refreshCookie(signIn(email, PASSWORD));
        assertStatus(202, sendJson("/api/auth/password-reset", Map.of("email", email)));
        String reset = tokenFrom(email, "reset-password");
        UUID userId = jdbc.queryForObject("select id from users where email = ?::citext", UUID.class, email);

        assertWaitsForLock(userId, () -> signIn(email, PASSWORD), 200);
        assertWaitsForLock(userId, () -> send(post("/api/auth/refresh").cookie(session)), 200);
        assertWaitsForLock(userId,
                () -> sendJson("/api/auth/password-reset/" + reset, Map.of("password", "Brand-New-Secret-2026")), 204);
    }

    @Test
    void oneRefreshTokenSentManyTimesAtOnceWorksOnce() throws Exception {
        Cookie session = refreshCookie(signIn(confirmedAccount(), PASSWORD));

        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            Callable<Integer> refresh = () -> send(post("/api/auth/refresh").cookie(session)).getResponse().getStatus();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : pool.invokeAll(Collections.nCopies(6, refresh))) {
                statuses.add(result.get());
            }
            assertEquals(1, Collections.frequency(statuses, 200), statuses.toString());
            assertEquals(5, Collections.frequency(statuses, 401), statuses.toString());
        }
    }

    // ---- helpers --------------------------------------------------------

    private MvcResult confirm(String link, String password) throws Exception {
        return sendJson("/api/auth/verify-email/" + link, Map.of("password", password));
    }

    /** The request does not finish while the account is locked, and does once it is free. */
    private void assertWaitsForLock(UUID userId, Callable<MvcResult> request, int expected) throws Exception {
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<MvcResult> result;
            locks.lock(User.class, userId);
            try {
                result = pool.submit(request);
                assertThrows(TimeoutException.class, () -> result.get(700, TimeUnit.MILLISECONDS));
            } finally {
                locks.markAsCompleted(User.class, userId);
            }
            assertStatus(expected, result.get(5, TimeUnit.SECONDS));
        }
    }

    private static String newEmail() {
        return "user-" + UUID.randomUUID().toString().substring(0, 12) + "@example.test";
    }

    private String confirmedAccount() throws Exception {
        String email = newEmail();
        assertStatus(202, signUp("Nora Test", email, PASSWORD));
        assertStatus(204, confirm(tokenFrom(email, "verify-email"), PASSWORD));
        return email;
    }

    private MvcResult signUp(String name, String email, String password) throws Exception {
        return sendJson("/api/auth/sign-up", Map.of("displayName", name, "email", email, "password", password));
    }

    private MvcResult signIn(String email, String password) throws Exception {
        return sendJson("/api/auth/sign-in", Map.of("email", email, "password", password));
    }

    private MvcResult sendJson(String path, Map<String, String> body) throws Exception {
        return send(post(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private MvcResult send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private static void assertStatus(int expected, MvcResult result) throws Exception {
        assertEquals(expected, result.getResponse().getStatus(),
                result.getRequest().getRequestURI() + " answered " + result.getResponse().getContentAsString());
    }

    private void assertField(String field, MvcResult result) throws Exception {
        assertStatus(400, result);
        assertEquals(field, body(result).get("field").asString());
    }

    private static Cookie refreshCookie(MvcResult result) {
        Cookie cookie = result.getResponse().getCookie("refresh_token");
        assertNotNull(cookie, "no refresh cookie");
        return new Cookie("refresh_token", cookie.getValue());
    }

    private static List<String> mailsTo(String email) {
        if (!Files.isDirectory(OUTBOX)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(OUTBOX)) {
            return files.filter(file -> file.toString().endsWith(".txt"))
                    .map(AccountFlowTest::read)
                    .filter(text -> text.startsWith("To: " + email))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Emails are sent on their own thread, so the file may appear a moment later. */
    private static String waitForMail(String email, String containing) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            for (String mail : mailsTo(email)) {
                if (mail.contains(containing)) {
                    return mail;
                }
            }
            Thread.sleep(50);
        }
        return fail("No email to " + email + " containing " + containing);
    }

    private static String tokenFrom(String email, String page) throws InterruptedException {
        return newTokenFrom(email, page, null);
    }

    private static String newTokenFrom(String email, String page, String previous) throws InterruptedException {
        Pattern pattern = Pattern.compile("/" + page + "/([A-Za-z0-9_-]+)");
        for (int i = 0; i < 100; i++) {
            for (String mail : mailsTo(email)) {
                Matcher matcher = pattern.matcher(mail);
                if (matcher.find() && !matcher.group(1).equals(previous)) {
                    return matcher.group(1);
                }
            }
            Thread.sleep(50);
        }
        return fail("No new " + page + " link for " + email);
    }
}
