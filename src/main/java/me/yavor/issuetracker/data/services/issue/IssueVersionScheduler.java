package me.yavor.issuetracker.data.services.issue;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.enums.DescriptionVersionSource;
import me.yavor.issuetracker.utils.exceptions.ExceptionLogger;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Decides when a version of a description is saved. The live text calls {@link #changed} whenever a person's changes
 * were saved; when nobody changes the text for the idle time, or the last person leaves, the version is written.
 * What is waiting lives in memory (one application instance only): a restart loses at most the versions that were
 * waiting, never a description.
 */
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(VersionProperties.class)
public class IssueVersionScheduler {
    private static final Logger logger = LogManager.getLogger(IssueVersionScheduler.class);

    private final Map<UUID, PendingVersion> pending = new ConcurrentHashMap<>();
    private final IssueVersionService issueVersionService;
    private final IssueVersionStore issueVersionStore;
    private final VersionProperties versionProperties;

    /** The description of the issue was changed by this person just now. */
    public void changed(UUID workspaceId, UUID issueId, UUID userId) {
        pending.put(issueId, new PendingVersion(workspaceId, userId, Instant.now()));
    }

    /** The last person who had the text open left: the version is saved now, if something is waiting. */
    public void closed(UUID issueId) {
        PendingVersion waiting = pending.remove(issueId);

        if (waiting != null) {
            save(issueId, waiting, DescriptionVersionSource.CLOSED);
        }
    }

    @Scheduled(fixedDelayString = "PT15S")
    void saveIdle() {
        Instant limit = Instant.now().minus(versionProperties.descriptionVersionIdle());

        pending.forEach((issueId, waiting) -> {
            // Removed only if nobody changed the text again in the meantime.
            if (waiting.changedAt().isBefore(limit) && pending.remove(issueId, waiting)) {
                save(issueId, waiting, DescriptionVersionSource.IDLE);
            }
        });
    }

    @Scheduled(cron = "0 30 3 * * *")
    void deleteOld() {
        try {
            int deleted = issueVersionStore.deleteOlderThan(versionProperties.descriptionVersionRetention());

            logger.info("Deleted {} old description versions", deleted);
        } catch (RuntimeException failure) {
            ExceptionLogger.logException(failure);
        }
    }

    private void save(UUID issueId, PendingVersion waiting, DescriptionVersionSource source) {
        try {
            issueVersionService.save(waiting.workspaceId(), issueId, waiting.userId(), source);
        } catch (RuntimeException failure) {
            ExceptionLogger.logException(failure);
        }
    }
}
