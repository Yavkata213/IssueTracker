package me.yavor.issuetracker.data.services.mail;

import me.yavor.issuetracker.utils.exceptions.impl.technical.UnknownTechnicalException;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Development: writes each email to a text file. The folder holds working links, so it is gitignored. */
@Component
@ConditionalOnExpression("'${spring.mail.host:}'.isEmpty() and !'${app.mail.outbox-dir:}'.isEmpty()")
public class OutboxMailer implements Mailer {
    private static final Logger logger = LogManager.getLogger(OutboxMailer.class);

    private final Path directory;

    public OutboxMailer(MailProperties mailProperties) {
        this.directory = Path.of(mailProperties.mail().outboxDir());
    }

    @Override
    public void send(MailMessage message) {
        String name = "%s_%s_%s.txt".formatted(
                DateUtils.nowFormatted(),
                message.to().replaceAll("[^a-zA-Z0-9._-]", "_"),
                UUID.randomUUID().toString().substring(0, 8));
        String content = "To: %s%nSubject: %s%n%n%s%n".formatted(message.to(), message.subject(), message.text());

        try {
            Files.createDirectories(directory);
            // Written under another name first, so the .txt file is complete as soon as it appears.
            Path partial = directory.resolve(name + ".part");
            Files.writeString(partial, content, StandardCharsets.UTF_8);
            Files.move(partial, directory.resolve(name));
            logger.info("Email written to the outbox folder");
        } catch (IOException e) {
            throw new UnknownTechnicalException("Could not write an email to the outbox", e);
        }
    }
}
