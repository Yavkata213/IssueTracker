package me.yavor.issuetracker.data.dtos.account;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The new password of a reset. */
public record NewPasswordRequest(
        @NotNull(message = "Enter a password.") @Size(max = 200, message = "The password is too long.") String password) {

    @Override
    public String toString() {
        return "NewPasswordRequest[hidden]";
    }
}
