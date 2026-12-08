package me.yavor.issuetracker.data;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The basic rules the database enforces on its own (V1__init.sql): text is not blank and not longer
 * than the frontend's limit, numbers are in range, colours are #RRGGBB, role scope matches section_id.
 * Written with plain SQL on purpose: it is what a writer that skips the Java checks would do.
 */
@SpringBootTest
class DatabaseRulesTest {
    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";

    @Autowired
    private JdbcTemplate jdbc;

    // ---- helpers --------------------------------------------------------

    private void assertRejected(String sqlState, String sql, Object... arguments) {
        DataIntegrityViolationException refused =
                assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(sql, arguments), sql);

        assertEquals(sqlState, ((SQLException) refused.getMostSpecificCause()).getSQLState(), sql);
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into users (id, email, password_hash, display_name) values (?, ?, 'hash', 'Test Person')",
                id, id + "@example.test");
        return id;
    }

    private UUID newWorkspace(UUID owner) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into workspaces (id, name, slug, owner_id) values (?, 'Test', ?, ?)",
                id, "ws-" + id.toString().substring(0, 8), owner);
        return id;
    }

    private UUID newSection(UUID workspace, String key) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into sections (id, workspace_id, name, key) values (?, ?, 'Section', ?)", id, workspace, key);
        return id;
    }

    private UUID newStatus(UUID workspace, UUID section) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into statuses (id, workspace_id, section_id, name, position) values (?, ?, ?, 'To do', 0)",
                id, workspace, section);
        return id;
    }

    // ---- tests ----------------------------------------------------------

    @Test
    void accountsNeedAUsableNameAndEmail() {
        String insert = "insert into users (id, email, password_hash, display_name) values (?, ?, ?, ?)";

        assertRejected(CHECK_VIOLATION, insert, UUID.randomUUID(), "ab", "hash", "Name");
        assertRejected(CHECK_VIOLATION, insert, UUID.randomUUID(), "a".repeat(250) + "@b.de", "hash", "Name");
        assertRejected(CHECK_VIOLATION, insert, UUID.randomUUID(), "ok@example.test", "", "Name");
        assertRejected(CHECK_VIOLATION, insert, UUID.randomUUID(), "ok@example.test", "hash", "   ");
        assertRejected(CHECK_VIOLATION, insert, UUID.randomUUID(), "ok@example.test", "hash", "n".repeat(81));
        assertRejected("23502", insert, UUID.randomUUID(), "ok@example.test", "hash", null);

        assertDoesNotThrow(() -> jdbc.update(insert, UUID.randomUUID(), UUID.randomUUID() + "@example.test", "hash",
                "n".repeat(80)));
    }

    @Test
    void workspacesAndPermissionsAreLimited() {
        UUID owner = newUser();
        String insert = "insert into workspaces (id, name, slug, owner_id) values (?, ?, ?, ?)";

        assertRejected(CHECK_VIOLATION, insert, UUID.randomUUID(), "   ", "slug-one", owner);
        assertRejected(CHECK_VIOLATION, insert, UUID.randomUUID(), "n".repeat(61), "slug-two", owner);
        assertRejected(CHECK_VIOLATION, insert, UUID.randomUUID(), "Name", "Bad Slug", owner);

        assertRejected(CHECK_VIOLATION, "insert into permissions (key, name, scope, category, sort_order) "
                + "values ('Not A Key', 'Name', 'SECTION', 'Category', 1000)");
        assertRejected(CHECK_VIOLATION, "insert into permissions (key, name, scope, category, sort_order) "
                + "values ('a.b', 'Name', 'SECTION', '', 1001)");
        // One place in the list per scope.
        assertRejected(UNIQUE_VIOLATION, "insert into permissions (key, name, scope, category, sort_order) "
                + "values ('a.b', 'Name', 'SECTION', 'Category', 2)");
    }

    @Test
    void aRoleBelongsToTheWorkspaceOrToOneSection() {
        UUID workspace = newWorkspace(newUser());
        UUID section = newSection(workspace, "AAA");
        UUID other = newSection(workspace, "BBB");
        String insert = "insert into roles (workspace_id, scope, section_id, name) values (?, cast(? as role_scope), ?, ?)";

        // A workspace role has no section, a section role has one.
        assertRejected(CHECK_VIOLATION, insert, workspace, "WORKSPACE", section, "Role");
        assertRejected(CHECK_VIOLATION, insert, workspace, "SECTION", null, "Role");
        assertRejected(CHECK_VIOLATION, insert, workspace, "SECTION", section, " ");
        assertRejected(CHECK_VIOLATION, insert, workspace, "SECTION", section, "n".repeat(41));
        assertRejected(CHECK_VIOLATION, "insert into roles (workspace_id, scope, name, description) "
                + "values (?, 'WORKSPACE', 'Role', ?)", workspace, "d".repeat(201));

        // Every section has its own roles: the same name can exist in each, never twice in one.
        assertDoesNotThrow(() -> jdbc.update(insert, workspace, "WORKSPACE", null, "Member"));
        assertDoesNotThrow(() -> jdbc.update(insert, workspace, "SECTION", section, "Member"));
        assertDoesNotThrow(() -> jdbc.update(insert, workspace, "SECTION", other, "Member"));
        assertRejected(UNIQUE_VIOLATION, insert, workspace, "SECTION", section, "MEMBER");
        assertRejected(UNIQUE_VIOLATION, insert, workspace, "WORKSPACE", null, "member");
    }

    @Test
    void deletingASectionOrAWorkspaceRemovesItsRolesEvenThoughTheyAreItsDefaultRole() {
        UUID workspace = newWorkspace(newUser());
        UUID section = newSection(workspace, "FFF");

        UUID sectionMember = UUID.randomUUID();
        jdbc.update("insert into roles (id, workspace_id, scope, section_id, name, is_system) "
                + "values (?, ?, 'SECTION', ?, 'Member', true)", sectionMember, workspace, section);
        jdbc.update("update sections set default_role_id = ? where id = ?", sectionMember, section);

        assertEquals(1, jdbc.update("delete from sections where id = ?", section));
        assertEquals(0, jdbc.queryForObject("select count(*) from roles where id = ?", Integer.class, sectionMember));

        UUID workspaceMember = UUID.randomUUID();
        jdbc.update("insert into roles (id, workspace_id, scope, name) values (?, ?, 'WORKSPACE', 'Member')",
                workspaceMember, workspace);
        jdbc.update("update workspaces set default_role_id = ? where id = ?", workspaceMember, workspace);

        assertEquals(1, jdbc.update("delete from workspaces where id = ?", workspace));
        assertEquals(0, jdbc.queryForObject("select count(*) from roles where workspace_id = ?", Integer.class, workspace));
    }

    @Test
    void sectionsStatusesAndCategoriesAreLimited() {
        UUID workspace = newWorkspace(newUser());
        UUID section = newSection(workspace, "CCC");

        String insertSection = "insert into sections (workspace_id, name, key, icon, description, issue_counter) "
                + "values (?, ?, ?, ?, ?, ?)";
        assertRejected(CHECK_VIOLATION, insertSection, workspace, " ", "DDD", "folder", null, 0);
        assertRejected(CHECK_VIOLATION, insertSection, workspace, "n".repeat(61), "DDD", "folder", null, 0);
        assertRejected(CHECK_VIOLATION, insertSection, workspace, "Name", "DDD", "i".repeat(41), null, 0);
        assertRejected(CHECK_VIOLATION, insertSection, workspace, "Name", "DDD", "folder", "d".repeat(281), 0);
        assertRejected(CHECK_VIOLATION, insertSection, workspace, "Name", "DDD", "folder", null, -1);
        assertDoesNotThrow(() -> jdbc.update(insertSection, workspace, "n".repeat(60), "DDD", "i".repeat(40),
                "d".repeat(280), 0));

        String insertStatus = "insert into statuses (workspace_id, section_id, name, color, position) values (?, ?, ?, ?, ?)";
        assertRejected(CHECK_VIOLATION, insertStatus, workspace, section, "n".repeat(41), "#112233", 0);
        assertRejected(CHECK_VIOLATION, insertStatus, workspace, section, "Name", "red", 0);
        assertRejected(CHECK_VIOLATION, insertStatus, workspace, section, "Name", "#12345", 0);
        assertRejected(CHECK_VIOLATION, insertStatus, workspace, section, "Name", "#112233", -1);
        assertDoesNotThrow(() -> jdbc.update(insertStatus, workspace, section, "n".repeat(40), "#1a2B3c", 0));
        assertDoesNotThrow(() -> jdbc.update(insertStatus, workspace, section, "No colour", null, 1));

        String insertCategory = "insert into categories (workspace_id, section_id, name, description, color) values (?, ?, ?, ?, ?)";
        assertRejected(CHECK_VIOLATION, insertCategory, workspace, section, "n".repeat(41), null, null);
        assertRejected(CHECK_VIOLATION, insertCategory, workspace, section, "Name", "d".repeat(201), null);
        assertRejected(CHECK_VIOLATION, insertCategory, workspace, section, "Name", null, "#GGGGGG");
    }

    @Test
    void issuesCommentsAndAttachmentsAreLimited() {
        UUID workspace = newWorkspace(newUser());
        UUID section = newSection(workspace, "EEE");
        UUID status = newStatus(workspace, section);

        String insertIssue = "insert into issues (workspace_id, section_id, number, title, status_id, effort_hours) "
                + "values (?, ?, ?, ?, ?, ?)";
        assertRejected(CHECK_VIOLATION, insertIssue, workspace, section, 0, "Title", status, null);
        assertRejected(CHECK_VIOLATION, insertIssue, workspace, section, 1, "  ", status, null);
        assertRejected(CHECK_VIOLATION, insertIssue, workspace, section, 1, "t".repeat(201), status, null);
        assertRejected(CHECK_VIOLATION, insertIssue, workspace, section, 1, "Title", status, 1000);
        assertRejected(CHECK_VIOLATION, insertIssue, workspace, section, 1, "Title", status, -1);
        UUID issue = UUID.randomUUID();
        assertDoesNotThrow(() -> jdbc.update("insert into issues (id, workspace_id, section_id, number, title, status_id, effort_hours) "
                + "values (?, ?, ?, 1, ?, ?, 999)", issue, workspace, section, "t".repeat(200), status));

        String insertComment = "insert into issue_comments (workspace_id, issue_id, body) values (?, ?, ?)";
        assertRejected(CHECK_VIOLATION, insertComment, workspace, issue, "   ");
        assertRejected(CHECK_VIOLATION, insertComment, workspace, issue, "b".repeat(5001));
        assertDoesNotThrow(() -> jdbc.update(insertComment, workspace, issue, "b".repeat(5000)));

        String insertAttachment = "insert into attachments (workspace_id, issue_id, file_name, content_type, size_bytes) "
                + "values (?, ?, ?, 'image/png', ?)";
        assertRejected(CHECK_VIOLATION, insertAttachment, workspace, issue, "", 10);
        assertRejected(CHECK_VIOLATION, insertAttachment, workspace, issue, "f".repeat(256), 10);
        assertRejected(CHECK_VIOLATION, insertAttachment, workspace, issue, "file.png", 0);
        assertRejected(CHECK_VIOLATION, insertAttachment, workspace, issue, "file.png", 10 * 1024 * 1024 + 1);
        assertDoesNotThrow(() -> jdbc.update(insertAttachment, workspace, issue, "file.png", 10 * 1024 * 1024));

        // Only an image can be shown inside the description.
        assertRejected(CHECK_VIOLATION, "insert into attachments (workspace_id, issue_id, file_name, content_type, size_bytes, is_inline) "
                + "values (?, ?, 'a.pdf', 'application/pdf', 10, true)", workspace, issue);
    }

    @Test
    void presetsAndSignInCountersAreLimited() {
        UUID owner = newUser();
        UUID workspace = newWorkspace(owner);

        String insertPreset = "insert into presets (workspace_id, owner_id, name) values (?, ?, ?)";
        assertRejected(CHECK_VIOLATION, insertPreset, workspace, owner, "n".repeat(121));
        assertRejected(CHECK_VIOLATION, insertPreset, workspace, owner, "");
        assertDoesNotThrow(() -> jdbc.update(insertPreset, workspace, owner, "n".repeat(120)));

        assertRejected(CHECK_VIOLATION,
                "insert into login_attempts (email, failed_count) values ('rules@example.test', -1)");
    }
}
