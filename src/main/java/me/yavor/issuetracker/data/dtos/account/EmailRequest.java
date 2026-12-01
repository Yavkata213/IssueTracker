package me.yavor.issuetracker.data.dtos.account;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Asks for an email: a new confirmation link, or a password reset link. */
public record EmailRequest(
        @NotNull(message = "Enter a valid email address.") @Size(max = 320, message = "Enter a valid email address.") String email) {
}
