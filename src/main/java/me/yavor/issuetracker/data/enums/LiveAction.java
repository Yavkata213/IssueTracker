package me.yavor.issuetracker.data.enums;

/**
 * Changes announced to live connections that the audit log does not record (the audit actions are announced as they
 * are). The value is what the client receives in {@code action}.
 */
public enum LiveAction {
    ISSUE_UPDATED("issue.updated"),
    ISSUE_MOVED("issue.moved"),
    ISSUE_COMPLETED("issue.completed"),
    ISSUE_REOPENED("issue.reopened");

    private final String value;

    LiveAction(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }
}
