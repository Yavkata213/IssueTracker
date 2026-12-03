package me.yavor.issuetracker.data.dtos.workspace;

import java.util.List;

/** One page of the members table (type WorkspaceMemberPage); {@code total} counts the matching rows over all pages. */
public record WorkspaceMemberPageResponse(List<WorkspaceMemberResponse> items, long total,
                                          MemberCountsResponse counts) {
}
