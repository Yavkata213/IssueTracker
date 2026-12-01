package me.yavor.issuetracker.data.dtos.account;

import me.yavor.issuetracker.data.entities.account.User;

import java.util.UUID;

/** A user as the frontend knows it (type User). Never carries the password hash. */
public record UserResponse(UUID id, String email, String displayName, String avatarUrl) {
    public static UserResponse of(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getAvatarUrl());
    }
}
