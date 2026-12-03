package me.yavor.issuetracker;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;

import java.util.regex.Pattern;

/**
 * For development, while {@code V1__init.sql} is still edited in place: when an already applied migration
 * was changed or removed, Flyway refuses to start. Instead of that this empties the schema and migrates
 * again, so a changed migration never needs a manual step. A new migration (V2, ...) is simply applied
 * and keeps the data.
 *
 * <p>Destructive, so it only runs against a database on this machine; any other address migrates normally
 * and fails on a changed migration as Flyway does.
 */
class DevelopmentMigrationStrategy implements FlywayMigrationStrategy {
    private static final Logger logger = LogManager.getLogger(DevelopmentMigrationStrategy.class);
    private static final Pattern LOCAL_DATABASE = Pattern.compile("^jdbc:postgresql://(localhost|127\\.0\\.0\\.1|\\[::1])[:/].*");

    private final String databaseUrl;

    DevelopmentMigrationStrategy(String databaseUrl) {
        this.databaseUrl = databaseUrl;
    }

    @Override
    public void migrate(Flyway flyway) {
        try {
            flyway.migrate();
        } catch (FlywayValidateException changedMigration) {
            if (!LOCAL_DATABASE.matcher(databaseUrl).matches()) {
                throw changedMigration;
            }

            logger.warn("A migration that was already applied has changed: emptying the local database and migrating again.");
            flyway.clean();
            flyway.migrate();
        }
    }
}
