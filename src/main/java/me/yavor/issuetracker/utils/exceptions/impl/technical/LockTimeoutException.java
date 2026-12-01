package me.yavor.issuetracker.utils.exceptions.impl.technical;

import me.yavor.issuetracker.utils.exceptions.impl.TechnicalException;
import org.apache.logging.log4j.Level;

/** An object stayed locked for too long (HTTP 409). */
public class LockTimeoutException extends TechnicalException {
    public LockTimeoutException(String message) {
        super(message);
    }

    public LockTimeoutException(String message, Throwable throwable) {
        super(message, throwable);
    }

    @Override
    public Level logLevel() {
        return Level.WARN;
    }
}
