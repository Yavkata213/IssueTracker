package me.yavor.issuetracker.utils.threading;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Collections;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LockedExecutorTest {
    private final LockManager lockManager = new LockManager();
    private final List<String> events = Collections.synchronizedList(new ArrayList<>());
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final LockedExecutor lockedExecutor =
            new LockedExecutor(lockManager, new TransactionTemplate(transactionManager));

    @Test
    void theLockIsFreeAgainAfterTheWorkThrew() throws Exception {
        assertThrows(IllegalStateException.class, () -> lockedExecutor.run(String.class, "a", () -> {
            throw new IllegalStateException("failed");
        }));

        assertEquals("ok", otherThreadLocks("a"));
    }

    @Test
    void theLockIsKeptUntilTheTransactionCommitted() throws Exception {
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        CompletableFuture<String> waiting = new CompletableFuture<>();
        CompletableFuture<Void> secondDone = new CompletableFuture<>();
        doAnswer(invocation -> {
            // Started during the commit: it can only get the lock once the commit is over.
            waiting.complete(null);
            events.add("commit");
            return null;
        }).when(transactionManager).commit(any());

        String result = lockedExecutor.executeInTransaction(String.class, "b", () -> {
            CompletableFuture.runAsync(() -> {
                waiting.join();
                lockedExecutor.run(String.class, "b", () -> events.add("second"));
            }).thenRun(() -> secondDone.complete(null));
            events.add("work");
            return "done";
        });

        secondDone.get(5, TimeUnit.SECONDS);

        assertEquals("done", result);
        assertEquals(List.of("work", "commit", "second"), List.copyOf(events));
    }

    @Test
    void differentObjectsDoNotWaitForEachOther() {
        lockedExecutor.run(String.class, "c", () -> events.add(otherThreadLocksQuietly("d")));

        assertEquals(List.of("ok"), List.copyOf(events));
    }

    private String otherThreadLocks(String id) throws Exception {
        return CompletableFuture.supplyAsync(() -> lockedExecutor.execute(String.class, id, () -> "ok"))
                .get(5, TimeUnit.SECONDS);
    }

    private String otherThreadLocksQuietly(String id) {
        try {
            return otherThreadLocks(id);
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }
}
