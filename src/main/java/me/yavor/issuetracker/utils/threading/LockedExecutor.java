package me.yavor.issuetracker.utils.threading;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * The one place that takes a {@link LockManager} lock around a piece of work: it locks before the work
 * starts and completes the lock after it ended, also when the work throws (see "Locking" in CLAUDE.md).
 * Services inject this instead of the lock manager, so the order lock, work, complete is written once.
 *
 * <p>The caller names the type and id of the object being changed. Everyone who changes the same object
 * must use the same type and id, or they do not exclude each other. The work reads what it needs again
 * inside, because a value read before the lock may be outdated.
 *
 * <p>Use the {@code InTransaction} methods when the work is one transaction: the lock is then released
 * after the commit. Use the others when the work must not be one transaction, for example because a
 * counter has to stay saved when the work fails.
 */
@Component
@RequiredArgsConstructor
public class LockedExecutor {
    private final LockManager lockManager;
    private final TransactionTemplate transactionTemplate;

    /** Runs the work under the lock, without a transaction of its own. */
    public <T> T execute(Class<?> type, Object id, Supplier<T> work) {
        lockManager.lock(type, id);
        try {
            return work.get();
        } finally {
            lockManager.markAsCompleted(type, id);
        }
    }

    /** Runs the work under the lock, without a transaction of its own. */
    public void run(Class<?> type, Object id, Runnable work) {
        execute(type, id, () -> {
            work.run();
            return null;
        });
    }

    /**
     * Runs the work as one transaction under the lock. An exception rolls the transaction back; a refusal
     * that must keep its changes returns a result from the work and is thrown by the caller afterwards.
     */
    public <T> T executeInTransaction(Class<?> type, Object id, Supplier<T> work) {
        return execute(type, id, () -> transactionTemplate.execute(status -> work.get()));
    }

    /** Runs the work as one transaction under the lock. */
    public void runInTransaction(Class<?> type, Object id, Runnable work) {
        execute(type, id, () -> {
            transactionTemplate.executeWithoutResult(status -> work.run());
            return null;
        });
    }
}
