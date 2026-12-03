package me.yavor.issuetracker.data.services.workspace;

import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The seeded permission catalog and the PermissionKey enum (and so the frontend's keys) must agree. */
@SpringBootTest
class PermissionCatalogTest {
    @Autowired
    private JdbcTemplate jdbc;

    private Set<String> seeded(RoleScope scope) {
        return new LinkedHashSet<>(jdbc.queryForList(
                "select key from permissions where scope = cast(? as role_scope) order by sort_order",
                String.class, scope.name()));
    }

    private static Set<String> declared(RoleScope scope) {
        return PermissionKey.ofScope(scope).stream().map(PermissionKey::key)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Test
    void theEnumListsExactlyTheSeededKeys() {
        assertEquals(14, declared(RoleScope.WORKSPACE).size());
        assertEquals(13, declared(RoleScope.SECTION).size());

        assertEquals(declared(RoleScope.WORKSPACE), seeded(RoleScope.WORKSPACE));
        assertEquals(declared(RoleScope.SECTION), seeded(RoleScope.SECTION));
        assertEquals(PermissionKey.values().length, Arrays.stream(PermissionKey.values()).map(PermissionKey::key).distinct().count());
    }

    @Test
    void permissionsAreGroupedInCategoriesInOrder() {
        assertEquals(List.of("Sections", "Users", "Workspace"), categories(RoleScope.WORKSPACE));
        assertEquals(List.of("Access", "Issues", "Section configuration", "Section members"),
                categories(RoleScope.SECTION));

        // The section permissions the product asked for.
        Map<String, String> categoryOf = jdbc.queryForList("select key, category from permissions").stream()
                .collect(Collectors.toMap(row -> (String) row.get("key"), row -> (String) row.get("category")));

        assertEquals("Access", categoryOf.get("section.view"));
        assertEquals("Issues", categoryOf.get("issue.create"));
        assertEquals("Sections", categoryOf.get("workspace.sections.view"));
    }

    private List<String> categories(RoleScope scope) {
        return jdbc.queryForList("""
                select category from permissions where scope = cast(? as role_scope)
                group by category order by min(sort_order)""", String.class, scope.name());
    }
}
