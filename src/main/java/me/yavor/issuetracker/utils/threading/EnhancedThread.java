package me.yavor.issuetracker.utils.threading;

import me.yavor.issuetracker.utils.exceptions.ExceptionLogger;

/** Starts a task on its own thread. Whatever it throws, errors included, is written to the log. */
public class EnhancedThread extends Thread {
    private final Runnable request;

    public EnhancedThread(Runnable request) {
        this.request = request;
        start();
    }

    @Override
    public void run() {
        try {
            this.request.run();
        } catch (Throwable e) {
            ExceptionLogger.logException(e);
        }
    }
}
