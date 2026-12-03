package me.yavor.issuetracker.data.repositories.workspace;

import java.util.UUID;

/** How many members hold a role. */
public interface RoleMemberCount {
    UUID getRoleId();

    long getMembers();
}
