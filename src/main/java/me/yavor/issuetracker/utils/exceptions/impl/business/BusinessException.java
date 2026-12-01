package me.yavor.issuetracker.utils.exceptions.impl.business;

import me.yavor.issuetracker.utils.exceptions.BaseException;
import org.apache.logging.log4j.Level;

public abstract class BusinessException extends BaseException {
    public BusinessException(String message) {
        super(message);
    }

    public BusinessException(String message, Throwable throwable) {
        super(message, throwable);
    }

    @Override
    public Level logLevel() {
        return Level.INFO;
    }
}
