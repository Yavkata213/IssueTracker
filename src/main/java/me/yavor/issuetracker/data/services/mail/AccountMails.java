package me.yavor.issuetracker.data.services.mail;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.services.security.properties.AccountProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Duration;

/** The texts of the account emails. The links lead to pages of the frontend. */
@Service
@EnableConfigurationProperties(MailProperties.class)
@RequiredArgsConstructor
public class AccountMails {
    private final ApplicationEventPublisher applicationEventPublisher;
    private final MailProperties mailProperties;
    private final AccountProperties accountProperties;

    public void sendVerification(String to, String token) {
        publish(to, "Confirm your email address", """
                Open this link to confirm your email address. It works for %s.

                %s

                If you did not create an account, you can ignore this message."""
                .formatted(describe(accountProperties.verificationLinkLifetime()), link("/verify-email/" + token)));
    }

    /** Sent when someone signs up with an address that already has an account. */
    public void sendAccountExists(String to) {
        publish(to, "You already have an account", """
                Someone tried to create an account with this email address, but it already has one.

                Sign in: %s
                Forgot your password: %s

                If this was not you, you can ignore this message."""
                .formatted(link("/sign-in"), link("/forgot-password")));
    }

    public void sendPasswordReset(String to, String token) {
        publish(to, "Choose a new password", """
                Open this link to choose a new password. It works for %s.

                %s

                If you did not ask for this, you can ignore this message. Your password stays as it is."""
                .formatted(describe(accountProperties.resetLinkLifetime()), link("/reset-password/" + token)));
    }

    /** "24 hours" or "90 minutes". Seconds are dropped, so a link never claims to work longer than it does. */
    static String describe(Duration lifetime) {
        long minutes = lifetime.toMinutes();
        boolean wholeHours = minutes % 60 == 0;
        long amount = wholeHours
                ? minutes / 60
                : minutes;
        String unit = wholeHours
                ? "hour"
                : "minute";
        String plural = amount == 1
                ? ""
                : "s";
        return amount + " " + unit + plural;
    }

    private String link(String path) {
        return mailProperties.frontendUrl().replaceAll("/+$", "") + path;
    }

    private void publish(String to, String subject, String text) {
        applicationEventPublisher.publishEvent(new MailMessage(to, subject, text));
    }
}
