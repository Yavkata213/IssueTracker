package me.yavor.issuetracker.data.services.mail;

/** A plain-text email. */
public record MailMessage(String to, String subject, String text) {
}
