package me.yavor.issuetracker;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EntityScan(basePackages = "me.yavor.issuetracker.data.entities")
@EnableJpaRepositories(basePackages = "me.yavor.issuetracker.data.repositories")
public class ProjectConfiguration {
    /** Off unless the profile that develops the application turns it on (see application.yaml); tests have their own. */
    @Bean
    @Profile("!test")
    @ConditionalOnProperty(name = "app.database.rebuild-on-migration-change", havingValue = "true")
    FlywayMigrationStrategy developmentMigrationStrategy(@Value("${spring.datasource.url}") String databaseUrl) {
        return new DevelopmentMigrationStrategy(databaseUrl);
    }
}
