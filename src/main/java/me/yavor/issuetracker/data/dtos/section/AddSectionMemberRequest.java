package me.yavor.issuetracker.data.dtos.section;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** POST /sections/{id}/members: who joins the section and with which section role. */
public record AddSectionMemberRequest(
        @NotNull(message = "Choose a person.") UUID userId,
        @NotNull(message = "Choose a role.") UUID roleId) {
}
