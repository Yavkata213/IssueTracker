package me.yavor.issuetracker.data.services.mail;

/** Delivers an email: over SMTP when a mail server is configured, otherwise into a local folder. */
public interface Mailer {
    void send(MailMessage message);
}
