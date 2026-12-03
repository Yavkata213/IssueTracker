package me.yavor.issuetracker.data.repositories.workspace;

import java.util.UUID;

/** The public part of an account, as selected by the member queries. */
public interface UserRow {
    UUID getUserId();

    String getEmail();

    String getDisplayName();

    String getAvatarUrl();
}
