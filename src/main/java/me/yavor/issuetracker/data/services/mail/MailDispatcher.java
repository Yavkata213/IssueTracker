package me.yavor.issuetracker.data.services.mail;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.utils.threading.EnhancedThread;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends a published {@link MailMessage} once the database change behind it is committed, on its own
 * thread: a link is never mailed for data that was rolled back, and the request does not take longer
 * for an address that has an account than for one that has none.
 */
@Component
@RequiredArgsConstructor
public class MailDispatcher {
    private final Mailer mailer;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMail(MailMessage message) {
        new EnhancedThread(() -> mailer.send(message));
    }
}
