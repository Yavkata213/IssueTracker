package me.yavor.issuetracker.data.dtos.workspace;

import java.time.Instant;
import java.util.UUID;

/** The invitation behind an INVITED row of the members table (type InvitationInfo). Filled when invitations are built. */
public record InvitationInfoResponse(UUID id, String email, String invitedByName, Instant expiresAt, boolean expired) {
}
