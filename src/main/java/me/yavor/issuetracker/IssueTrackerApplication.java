package me.yavor.issuetracker;

import me.yavor.issuetracker.utils.exceptions.ExceptionLogger;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class IssueTrackerApplication {

	public static void main(String[] args) {
		// Whatever ends a thread that nothing else watches over is written to the log files too.
		Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> ExceptionLogger.logException(throwable));

		SpringApplication.run(IssueTrackerApplication.class, args);
	}

}
