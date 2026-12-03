package me.yavor.issuetracker;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** A changed, already applied migration empties a local database; a new one keeps the data. */
@SpringBootTest
class DevelopmentMigrationStrategyTest {
    private static final String LOCAL_URL = "jdbc:postgresql://localhost:5432/issue_tracker";
    private static final String REMOTE_URL = "jdbc:postgresql://db.example.com:5432/issue_tracker";

    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void aChangedMigrationEmptiesTheLocalDatabaseAndMigratesAgain() {
        Flyway flyway = flyway();
        flyway.migrate();
        insertUser();
        changeAppliedMigration();

        new DevelopmentMigrationStrategy(LOCAL_URL).migrate(flyway);

        assertEquals(0, userCount());
        assertEquals(0, countMigrationsWithChecksum(1));
    }

    @Test
    void anUnchangedDatabaseKeepsItsData() {
        Flyway flyway = flyway();
        flyway.migrate();
        insertUser();

        new DevelopmentMigrationStrategy(LOCAL_URL).migrate(flyway);

        assertEquals(1, userCount());
    }

    @Test
    void aDatabaseOnAnotherMachineIsNeverEmptied() {
        Flyway flyway = flyway();
        flyway.migrate();
        insertUser();
        changeAppliedMigration();

        assertThrows(FlywayValidateException.class, () -> new DevelopmentMigrationStrategy(REMOTE_URL).migrate(flyway));
        assertEquals(1, userCount());

        // Leave the shared test database as the other tests expect it.
        new DevelopmentMigrationStrategy(LOCAL_URL).migrate(flyway);
    }

    private Flyway flyway() {
        Flyway flyway = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                .cleanDisabled(false).load();
        flyway.clean();

        return flyway;
    }

    private void insertUser() {
        jdbc.update("insert into users (email, display_name, password_hash) values (?, 'Dev Test', 'x')",
                "dev-" + System.nanoTime() + "@example.test");
    }

    private void changeAppliedMigration() {
        jdbc.update("update flyway_schema_history set checksum = 1 where version = '1'");
    }

    private long userCount() {
        return jdbc.queryForObject("select count(*) from users", Long.class);
    }

    private long countMigrationsWithChecksum(int checksum) {
        return jdbc.queryForObject("select count(*) from flyway_schema_history where checksum = ?", Long.class, checksum);
    }
}
