package me.yavor.issuetracker.data.dtos.account;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST /api/auth/sign-up. The rules for the values are checked by the service. */
public record SignUpRequest(
        @NotNull(message = "Enter your name.") @Size(max = 200, message = "The name is too long.") String displayName,
        @NotNull(message = "Enter a valid email address.") @Size(max = 320, message = "Enter a valid email address.") String email,
        @NotNull(message = "Enter a password.") @Size(max = 200, message = "The password is too long.") String password) {

    /** The password must never end up in a log. */
    @Override
    public String toString() {
        return "SignUpRequest[hidden]";
    }
}
