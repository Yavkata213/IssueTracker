package me.yavor.issuetracker.utils.exceptions.impl;

import me.yavor.issuetracker.utils.exceptions.BaseException;
import org.apache.logging.log4j.Level;

public abstract class TechnicalException extends BaseException {
    public TechnicalException(String message) {
        super(message);
    }

    public TechnicalException(String message, Throwable throwable) {
        super(message, throwable);
    }

    @Override
    public abstract Level logLevel();
}
