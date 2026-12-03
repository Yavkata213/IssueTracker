package me.yavor.issuetracker.data.repositories.workspace;

import java.util.UUID;

/** The number of members of a workspace: the result row of {@link WorkspaceMemberRepository#countByWorkspaceIds}. */
public interface MemberCount {
    UUID getWorkspaceId();

    long getMembers();
}
