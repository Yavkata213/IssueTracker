package me.yavor.issuetracker.utils.threading;

import me.yavor.issuetracker.utils.exceptions.impl.technical.LockTimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LockManagerTest {
    private static final Duration SHORT = Duration.ofMillis(100);

    private final LockManager locks = new LockManager();
    private final ExecutorService other = Executors.newFixedThreadPool(4);

    @AfterEach
    void nothingStaysLocked() {
        other.shutdownNow();
        assertEquals(0, locks.size());
    }

    @Test
    void anotherThreadWaitsUntilTheObjectIsCompleted() throws Exception {
        locks.lock(String.class, "a");
        CompletableFuture<Void> waiting = CompletableFuture.runAsync(() -> lockAndComplete("a"), other);

        assertThrows(TimeoutException.class, () -> waiting.get(200, TimeUnit.MILLISECONDS));
        locks.markAsCompleted(String.class, "a");
        waiting.get(5, TimeUnit.SECONDS);
    }

    @Test
    void otherIdsAndTypesAreNotBlocked() throws Exception {
        locks.lock(String.class, "a");
        try {
            CompletableFuture.runAsync(() -> {
                lockAndComplete("b");
                locks.lock(Integer.class, "a");
                locks.markAsCompleted(Integer.class, "a");
            }, other).get(5, TimeUnit.SECONDS);
        } finally {
            locks.markAsCompleted(String.class, "a");
        }
    }

    @Test
    void aThreadMayLockAgainAndCompletesEachLock() throws Exception {
        locks.lock(String.class, "a");
        locks.lock(String.class, "a");
        locks.markAsCompleted(String.class, "a");

        CompletableFuture<Void> waiting = CompletableFuture.runAsync(() -> lockAndComplete("a"), other);
        assertThrows(TimeoutException.class, () -> waiting.get(200, TimeUnit.MILLISECONDS));
        locks.markAsCompleted(String.class, "a");
        waiting.get(5, TimeUnit.SECONDS);
    }

    @Test
    void aTimeoutHoldsNothing() throws Exception {
        locks.lock(String.class, "b");
        try {
            CompletableFuture.runAsync(() -> {
                assertThrows(LockTimeoutException.class, () -> locks.lock(SHORT, String.class, "a", "b"));
                // "a" was taken first and given back.
                assertEquals(1, locks.size());
            }, other).get(5, TimeUnit.SECONDS);
        } finally {
            locks.markAsCompleted(String.class, "b");
        }
    }

    @Test
    void onlyTheHolderCanComplete() throws Exception {
        assertThrows(IllegalStateException.class, () -> locks.markAsCompleted(String.class, "a"));

        locks.lock(String.class, "a");
        try {
            CompletableFuture.runAsync(() -> assertThrows(IllegalStateException.class,
                    () -> locks.markAsCompleted(String.class, "a")), other).get(5, TimeUnit.SECONDS);
        } finally {
            locks.markAsCompleted(String.class, "a");
        }
    }

    @Test
    void severalIdsInAnyOrderDoNotBlockEachOther() throws Exception {
        int[] counter = {0};
        List<CompletableFuture<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Object[] ids = i % 2 == 0
                    ? new Object[] {"a", "b"}
                    : new Object[] {"b", "a"};
            tasks.add(CompletableFuture.runAsync(() -> {
                for (int round = 0; round < 500; round++) {
                    locks.lock(String.class, ids);
                    try {
                        counter[0]++;
                    } finally {
                        locks.markAsCompleted(String.class, ids);
                    }
                }
            }, other));
        }

        CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).get(20, TimeUnit.SECONDS);
        assertEquals(2000, counter[0]);
    }

    private void lockAndComplete(String id) {
        locks.lock(String.class, id);
        locks.markAsCompleted(String.class, id);
    }
}
