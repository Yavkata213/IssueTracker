package me.yavor.issuetracker.data.dtos.account;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST /api/auth/sign-in. */
public record SignInRequest(
        @NotNull(message = "Email or password is wrong.") @Size(max = 320, message = "Email or password is wrong.") String email,
        @NotNull(message = "Email or password is wrong.") @Size(max = 200, message = "Email or password is wrong.") String password) {

    @Override
    public String toString() {
        return "SignInRequest[hidden]";
    }
}
