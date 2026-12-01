package me.yavor.issuetracker.utils.threading;

/** What the {@link LockManager} locks: one object, named by its type and id. */
record LockKey(Class<?> type, Object id) {
}
