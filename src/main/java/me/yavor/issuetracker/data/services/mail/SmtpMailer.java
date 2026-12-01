package me.yavor.issuetracker.data.services.mail;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Sends through the SMTP server configured with spring.mail.*. */
@Component
@ConditionalOnExpression("!'${spring.mail.host:}'.isEmpty()")
@RequiredArgsConstructor
public class SmtpMailer implements Mailer {
    private final JavaMailSender javaMailSender;
    private final MailProperties mailProperties;

    @Override
    public void send(MailMessage message) {
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(mailProperties.mail().from());
        mail.setTo(message.to());
        mail.setSubject(message.subject());
        mail.setText(message.text());
        javaMailSender.send(mail);
    }
}
