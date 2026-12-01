package me.yavor.issuetracker.data.services.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under app.
 *
 * @param frontendUrl address of the web app, used to build the links in emails
 * @param mail        sender and local outbox
 */
@ConfigurationProperties(prefix = "app")
public record MailProperties(String frontendUrl, MailSettings mail) {
}
