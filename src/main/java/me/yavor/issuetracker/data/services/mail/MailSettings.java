package me.yavor.issuetracker.data.services.mail;

/**
 * Settings under app.mail.
 *
 * @param from      sender address
 * @param outboxDir folder for emails when no SMTP server is configured (development)
 */
public record MailSettings(String from, String outboxDir) {
}
