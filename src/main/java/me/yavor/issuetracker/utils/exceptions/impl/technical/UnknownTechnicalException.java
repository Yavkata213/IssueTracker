package me.yavor.issuetracker.utils.exceptions.impl.technical;

import me.yavor.issuetracker.utils.exceptions.impl.TechnicalException;
import org.apache.logging.log4j.Level;

public class UnknownTechnicalException extends TechnicalException {
    public UnknownTechnicalException(String message) {
        super(message);
    }

    public UnknownTechnicalException(String message, Throwable throwable) {
        super(message, throwable);
    }


    @Override
    public Level logLevel() {
        return Level.ERROR;
    }
}
