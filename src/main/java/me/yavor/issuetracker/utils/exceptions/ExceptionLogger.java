package me.yavor.issuetracker.utils.exceptions;

import me.yavor.issuetracker.utils.exceptions.impl.technical.UnknownTechnicalException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class ExceptionLogger {
    private static final Logger logger = LogManager.getLogger("exceptions");

    public static void logException(Throwable throwable) {
        if (throwable instanceof Exception exception) {
            logException(exception);
            return;
        }

        logException(new Exception(throwable));
    }

    public static void logException(Exception exception) {
        logException(parseException(exception));
    }

    public static void logException(BaseException exception) {
        logger.log(exception.logLevel(), exception.getMessage(), exception);
    }

    public static BaseException parseException(Exception exception) {
        return exception instanceof BaseException
                ? (BaseException) exception
                : new UnknownTechnicalException("Unknown technical exception occurred: " + exception.getMessage(), exception);
    }
}
