package me.yavor.issuetracker.data.repositories.workspace;

import me.yavor.issuetracker.data.enums.MemberStatus;

import java.time.LocalDateTime;
import java.util.UUID;

/** One row of the members table: the account and the membership in the workspace. */
public interface MemberRow extends UserRow {
    UUID getRoleId();

    String getRoleName();

    MemberStatus getStatus();

    LocalDateTime getJoinedAt();

    LocalDateTime getLastActiveAt();
}
