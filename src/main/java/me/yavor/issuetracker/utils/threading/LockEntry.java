package me.yavor.issuetracker.utils.threading;

import java.util.concurrent.locks.ReentrantLock;

/** The lock of one object of the {@link LockManager} and the number of those interested in it. */
final class LockEntry {
    final ReentrantLock lock = new ReentrantLock();
    /** Holds and waits. Only changed inside the compute methods of the manager's map. */
    int users;
}
