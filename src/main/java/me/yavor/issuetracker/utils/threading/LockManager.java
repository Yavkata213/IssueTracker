package me.yavor.issuetracker.utils.threading;

import me.yavor.issuetracker.utils.exceptions.impl.technical.LockTimeoutException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Locks objects by type and id, so that work on the same object runs one request after another while
 * other objects are not affected. The locks live in this application only: they do not cover a second
 * instance or changes made directly in the database. Inject the one component: a second manager
 * would not know about the locks of the first.
 *
 * <p>Services do not call this class: they use {@link LockedExecutor}, the one place that locks before
 * the work, completes after it, and keeps the transaction inside the lock:
 * <pre>{@code
 * lockedExecutor.runInTransaction(User.class, userId, () -> change(userId));
 * }</pre>
 * The work reads the data again inside, because a value read before the lock may be outdated.
 * Never call it from inside a {@code @Transactional} method: the commit would happen after the lock
 * is already free, and a waiting request would hold a database connection.
 *
 * <p>Pass all ids of one type in one call; they are taken in a fixed order, so two requests cannot
 * block each other. Code that locks several types must always take them in the same order.
 */
@Component
public class LockManager {
    private static final Duration MAX_WAIT = Duration.ofSeconds(10);
    /** Only locks that are held or waited for are kept. */
    private final Map<LockKey, LockEntry> locks = new ConcurrentHashMap<>();

    /**
     * Waits until every object is free and locks it. A thread may lock an object it already holds,
     * and completes it once per lock. Call this before the try block.
     *
     * @throws LockTimeoutException when an object stays locked too long; nothing is held then
     */
    public void lock(Class<?> type, Object... ids) {
        lock(MAX_WAIT, type, ids);
    }

    void lock(Duration maxWait, Class<?> type, Object... ids) {
        List<LockKey> acquired = new ArrayList<>();
        try {
            for (LockKey key : keys(type, ids)) {
                acquire(key, maxWait);
                acquired.add(key);
            }
        } catch (LockTimeoutException e) {
            acquired.forEach(this::release);
            throw e;
        }
    }

    /**
     * Frees objects locked by this thread. Call this in a finally block.
     *
     * @throws IllegalStateException when this thread does not hold one of them; nothing is freed then
     */
    public void markAsCompleted(Class<?> type, Object... ids) {
        List<LockKey> keys = keys(type, ids);

        for (LockKey key : keys) {
            LockEntry entry = locks.get(key);

            if (entry == null || !entry.lock.isHeldByCurrentThread()) {
                throw new IllegalStateException(
                        "This thread holds no lock on that %s".formatted(type.getSimpleName()));
            }
        }

        keys.forEach(this::release);
    }

    /** How many objects are locked or waited for. */
    int size() {
        return locks.size();
    }

    private static List<LockKey> keys(Class<?> type, Object... ids) {
        Objects.requireNonNull(type, "type");

        if (ids.length == 0) {
            throw new IllegalArgumentException("No ids to lock");
        }

        return Arrays.stream(ids)
                .map(id -> Objects.requireNonNull(id, "id"))
                .distinct()
                .sorted(Comparator.comparing(Object::toString))
                .map(id -> new LockKey(type, id))
                .toList();
    }

    private void acquire(LockKey key, Duration maxWait) {
        LockEntry entry = locks.compute(key, (ignored, existing) -> {
            LockEntry current = existing == null
                    ? new LockEntry()
                    : existing;
            current.users++;
            return current;
        });

        // The id is left out of the messages: it can be personal data, such as an email address.
        String name = key.type().getSimpleName();

        try {
            if (!entry.lock.tryLock(maxWait.toNanos(), TimeUnit.NANOSECONDS)) {
                forget(key);
                throw new LockTimeoutException("Waited too long for a lock on a %s".formatted(name));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            forget(key);
            throw new LockTimeoutException("Interrupted while waiting for a lock on a %s".formatted(name), e);
        }
    }

    private void release(LockKey key) {
        locks.get(key).lock.unlock();
        forget(key);
    }

    /** One hold or wait less; the last one removes the entry. */
    private void forget(LockKey key) {
        locks.computeIfPresent(key, (ignored, entry) -> --entry.users == 0
                ? null
                : entry);
    }
}
