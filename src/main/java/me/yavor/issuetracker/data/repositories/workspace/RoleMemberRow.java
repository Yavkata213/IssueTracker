package me.yavor.issuetracker.data.repositories.workspace;

import java.time.LocalDateTime;

/** A member holding a role, with the day they joined the workspace. */
public interface RoleMemberRow extends UserRow {
    LocalDateTime getJoinedAt();
}
