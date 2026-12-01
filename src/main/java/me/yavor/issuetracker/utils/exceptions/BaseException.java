package me.yavor.issuetracker.utils.exceptions;

import org.apache.logging.log4j.Level;

public abstract class BaseException extends RuntimeException {
    public BaseException(String message) {
        super(message);
    }

    public BaseException(String message, Throwable throwable) {
        super(message, throwable);
    }

    public abstract Level logLevel();
}
