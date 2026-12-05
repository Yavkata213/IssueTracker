package me.yavor.issuetracker.data.repositories.section;

import java.util.UUID;

/** How many issues use a status or a category. */
public interface IssueCount {
    UUID getId();

    long getIssues();
}
