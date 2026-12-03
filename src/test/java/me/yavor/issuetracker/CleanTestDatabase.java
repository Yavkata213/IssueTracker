package me.yavor.issuetracker;

import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Every test run starts from an empty database with the current migration, whichever test class
 * starts the application first. (Picked up by component scanning, so all Spring tests share it.)
 */
@Configuration
class CleanTestDatabase {
    @Bean
    FlywayMigrationStrategy cleanThenMigrate() {
        return flyway -> {
            flyway.clean();
            flyway.migrate();
        };
    }
}
