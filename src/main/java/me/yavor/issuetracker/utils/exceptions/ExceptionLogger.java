package me.yavor.issuetracker.utils.exceptions;

import me.yavor.issuetracker.utils.exceptions.impl.business.BusinessException;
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

    /**
     * A refused request (a business exception without a cause) is one line: the stack trace of a 404 or a
     * validation error says nothing the message does not. Everything else is logged with its stack trace.
     */
    public static void logException(BaseException exception) {
        if (exception instanceof BusinessException && exception.getCause() == null) {
            logger.log(exception.logLevel(), "{}: {}", exception.getClass().getSimpleName(), exception.getMessage());
            return;
        }

        logger.log(exception.logLevel(), exception.getMessage(), exception);
    }

    public static BaseException parseException(Exception exception) {
        return exception instanceof BaseException
                ? (BaseException) exception
                : new UnknownTechnicalException("Unknown technical exception occurred: " + exception.getMessage(), exception);
    }
}
