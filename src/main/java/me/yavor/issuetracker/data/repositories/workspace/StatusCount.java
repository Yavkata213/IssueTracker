package me.yavor.issuetracker.data.repositories.workspace;

import me.yavor.issuetracker.data.enums.MemberStatus;

/** How many members of a workspace have a status. */
public interface StatusCount {
    MemberStatus getStatus();

    long getMembers();
}
