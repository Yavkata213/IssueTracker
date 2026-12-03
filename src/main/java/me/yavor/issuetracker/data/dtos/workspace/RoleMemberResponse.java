package me.yavor.issuetracker.data.dtos.workspace;

import java.time.Instant;

/** A person who holds a role and when they got it (type RoleMember). For a workspace role that is when they joined. */
public record RoleMemberResponse(UserSummaryResponse user, Instant addedAt) {
}
