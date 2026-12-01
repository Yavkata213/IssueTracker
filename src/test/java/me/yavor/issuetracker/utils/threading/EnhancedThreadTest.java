package me.yavor.issuetracker.utils.threading;

import me.yavor.issuetracker.utils.logging.LogCapture;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class EnhancedThreadTest {

    @Test
    void logsAnException() throws InterruptedException {
        assertLogged("broken task", () -> {
            throw new IllegalStateException("broken task");
        });
    }

    @Test
    void logsAnErrorToo() throws InterruptedException {
        assertLogged("broken class", () -> {
            throw new NoClassDefFoundError("broken class");
        });
    }

    private static void assertLogged(String message, Runnable task) throws InterruptedException {
        try (LogCapture log = LogCapture.of("exceptions")) {
            new EnhancedThread(task).join();

            LogEvent event = log.await(message);
            assertEquals(Level.ERROR, event.getLevel());
            assertNotNull(event.getThrown());
        }
    }
}
