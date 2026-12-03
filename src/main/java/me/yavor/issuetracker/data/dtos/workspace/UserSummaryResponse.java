package me.yavor.issuetracker.data.dtos.workspace;

import me.yavor.issuetracker.data.repositories.workspace.UserRow;

import java.util.UUID;

/** The public part of an account (type User). */
public record UserSummaryResponse(UUID id, String email, String displayName, String avatarUrl) {
    public static UserSummaryResponse of(UserRow row) {
        return new UserSummaryResponse(row.getUserId(), row.getEmail(), row.getDisplayName(), row.getAvatarUrl());
    }
}
