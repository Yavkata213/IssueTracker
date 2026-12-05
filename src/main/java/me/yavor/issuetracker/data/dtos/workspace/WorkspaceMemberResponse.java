package me.yavor.issuetracker.data.dtos.workspace;

import me.yavor.issuetracker.data.repositories.workspace.MemberRow;
import me.yavor.issuetracker.utils.general.DateUtils;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One row of the members table (type WorkspaceMember). {@code status} is ACTIVE, DEACTIVATED or INVITED;
 * only the first two exist until invitations are built, so {@code invitation} is null.
 */
public record WorkspaceMemberResponse(UserSummaryResponse user, UUID roleId, String roleName, String status,
                                      InvitationInfoResponse invitation, Instant joinedAt, Instant lastActiveAt,
                                      List<MemberSectionRoleResponse> sectionRoles) {
    public static WorkspaceMemberResponse of(MemberRow row, List<MemberSectionRoleResponse> sectionRoles) {
        return new WorkspaceMemberResponse(UserSummaryResponse.of(row), row.getRoleId(), row.getRoleName(),
                row.getStatus().name(), null, DateUtils.toInstant(row.getJoinedAt()),
                DateUtils.toInstant(row.getLastActiveAt()), sectionRoles);
    }
}
