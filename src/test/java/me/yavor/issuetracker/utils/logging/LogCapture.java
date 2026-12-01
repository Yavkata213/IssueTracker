package me.yavor.issuetracker.utils.logging;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Collects what one logger of log4j2.xml writes while it is open. The loggers are asynchronous, so
 * reading waits for the event.
 */
public final class LogCapture extends AbstractAppender implements AutoCloseable {
    private static final int WAIT_SECONDS = 5;

    private final BlockingQueue<LogEvent> events = new LinkedBlockingQueue<>();
    private final LoggerConfig loggerConfig;

    private LogCapture(LoggerConfig loggerConfig) {
        super("capture", null, null, true, Property.EMPTY_ARRAY);
        this.loggerConfig = loggerConfig;
    }

    /** @param logger name of a configured logger; empty for the root logger */
    public static LogCapture of(String logger) {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);

        LogCapture capture = new LogCapture(context.getConfiguration().getLoggerConfig(logger));
        capture.start();
        capture.loggerConfig.addAppender(capture, null, null);

        context.updateLoggers();

        return capture;
    }

    @Override
    public void append(LogEvent event) {
        // The event object is reused by the logger: keep a copy.
        events.add(event.toImmutable());
    }

    /** The next event whose message contains the text. */
    public LogEvent await(String text) throws InterruptedException {
        LogEvent event;

        while ((event = events.poll(WAIT_SECONDS, TimeUnit.SECONDS)) != null) {
            if (event.getMessage().getFormattedMessage().contains(text)) {
                return event;
            }
        }

        return fail("Nothing logged that contains: " + text);
    }

    @Override
    public void close() {
        loggerConfig.removeAppender(getName());

        stop();
    }
}
