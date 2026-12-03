package me.yavor.issuetracker.data.dtos.workspace;

/** The counters of the members tabs. They do not depend on the filters. */
public record MemberCountsResponse(long all, long active, long invited, long deactivated) {
}
