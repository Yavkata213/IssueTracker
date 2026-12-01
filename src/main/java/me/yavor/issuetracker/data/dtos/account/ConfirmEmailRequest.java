package me.yavor.issuetracker.data.dtos.account;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Confirms an email address: the password that was chosen at sign-up. */
public record ConfirmEmailRequest(
        @NotNull(message = "Enter your password.") @Size(max = 200, message = "The password is too long.") String password) {

    @Override
    public String toString() {
        return "ConfirmEmailRequest[hidden]";
    }
}
