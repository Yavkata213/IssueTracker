package me.yavor.issuetracker.data.services.workspace;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.RoleMemberResponse;
import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.entities.workspace.Workspace;
import me.yavor.issuetracker.data.entities.workspace.WorkspaceMember;
import me.yavor.issuetracker.data.entities.workspace.WorkspaceMemberId;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.MemberStatus;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.data.enums.WorkspaceAuditAction;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceMemberRepository;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.utils.exceptions.impl.business.ForbiddenException;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Who holds a workspace role, and handing roles out. A member has exactly one workspace role. */
@Service
@RequiredArgsConstructor
public class WorkspaceRoleMemberService {
    /** The most people offered when picking someone for a role. */
    static final int MAX_CANDIDATES = 20;

    private static final String MEMBER_NOT_FOUND = "Member not found.";

    private final RoleRepository roleRepository;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final UserRepository userRepository;
    private final WorkspaceAccess workspaceAccess;
    private final LockedExecutor lockedExecutor;
    private final AuditLogService auditLogService;

    /** The people who hold the role, in the order they joined. Needs {@code workspace.settings.roles}. */
    @Transactional(readOnly = true)
    public List<RoleMemberResponse> list(UUID userId, UUID workspaceId, UUID roleId) {
        workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_SETTINGS_ROLES);

        requireRole(workspaceId, roleId);

        return workspaceMemberRepository.findHolders(workspaceId, roleId).stream()
                .map(row -> new RoleMemberResponse(UserSummaryResponse.of(row), DateUtils.toInstant(row.getJoinedAt())))
                .toList();
    }

    /**
     * Active members who hold another role and could be given this one; the owner is never offered.
     * Needs {@code workspace.members.roles.assign}.
     */
    @Transactional(readOnly = true)
    public List<UserSummaryResponse> candidates(UUID userId, UUID workspaceId, UUID roleId, String search) {
        workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_MEMBERS_ROLES_ASSIGN);

        requireRole(workspaceId, roleId);

        Workspace workspace = requireWorkspace(workspaceId);

        return workspaceMemberRepository.findCandidates(workspaceId, roleId, workspace.getOwnerId(),
                        MemberStatus.ACTIVE, SearchText.likePattern(search), PageRequest.of(0, MAX_CANDIDATES)).stream()
                .map(UserSummaryResponse::of)
                .toList();
    }

    /**
     * Gives the person this role instead of the one they have. Needs {@code workspace.members.roles.assign}.
     * The Owner role cannot be handed out and the owner's role cannot be changed.
     */
    public RoleMemberResponse assign(UUID userId, UUID workspaceId, UUID roleId, UUID targetUserId, String clientIp) {
        return lockedExecutor.executeInTransaction(Workspace.class, workspaceId, () -> {
            workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_MEMBERS_ROLES_ASSIGN);

            Role role = requireRole(workspaceId, roleId);

            if (role.isSystem()) {
                throw new InvalidInputException("The Owner role cannot be assigned here.", "roleId");
            }

            WorkspaceMember member = requireChangeableMember(workspaceId, targetUserId);

            changeRole(userId, member, role, clientIp);

            return new RoleMemberResponse(userSummary(targetUserId), DateUtils.toInstant(member.getJoinedAt()));
        });
    }

    /** Takes the role from the person; they get the workspace's default role. Needs {@code workspace.members.roles.assign}. */
    public void reset(UUID userId, UUID workspaceId, UUID roleId, UUID targetUserId, String clientIp) {
        lockedExecutor.runInTransaction(Workspace.class, workspaceId, () -> {
            workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_MEMBERS_ROLES_ASSIGN);

            requireRole(workspaceId, roleId);

            WorkspaceMember member = requireChangeableMember(workspaceId, targetUserId);

            if (!member.getRoleId().equals(roleId)) {
                throw new ResourceNotFoundException(MEMBER_NOT_FOUND);
            }

            UUID defaultRoleId = requireWorkspace(workspaceId).getDefaultRoleId();

            if (defaultRoleId == null || defaultRoleId.equals(roleId)) {
                throw new InvalidInputException("This is the default role. Give the person another role instead.");
            }

            Role defaultRole = requireRole(workspaceId, defaultRoleId);

            changeRole(userId, member, defaultRole, clientIp);
        });
    }

    private void changeRole(UUID actorId, WorkspaceMember member, Role newRole, String clientIp) {
        String oldName = roleRepository.findById(member.getRoleId()).map(Role::getName).orElse("");

        member.setRoleId(newRole.getId());

        workspaceMemberRepository.saveAndFlush(member);

        auditLogService.workspaceEvent(member.getWorkspaceId(), actorId, WorkspaceAuditAction.MEMBER_ROLE_CHANGED,
                AuditTargetType.MEMBER, member.getUserId(), clientIp, Map.of("from", oldName, "to", newRole.getName()));
    }

    /** A member of the workspace whose role may be changed: not the owner. */
    private WorkspaceMember requireChangeableMember(UUID workspaceId, UUID targetUserId) {
        WorkspaceMember member = workspaceMemberRepository.findById(new WorkspaceMemberId(workspaceId, targetUserId))
                .orElseThrow(() -> new ResourceNotFoundException(MEMBER_NOT_FOUND));

        if (requireWorkspace(workspaceId).getOwnerId().equals(targetUserId)) {
            throw new ForbiddenException("The role of the workspace owner cannot be changed.");
        }

        return member;
    }

    private Role requireRole(UUID workspaceId, UUID roleId) {
        return roleRepository.findByIdAndWorkspaceIdAndScope(roleId, workspaceId, RoleScope.WORKSPACE)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found."));
    }

    private Workspace requireWorkspace(UUID workspaceId) {
        return workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found."));
    }

    private UserSummaryResponse userSummary(UUID targetUserId) {
        return userRepository.findById(targetUserId)
                .map(user -> new UserSummaryResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getAvatarUrl()))
                .orElseThrow(() -> new ResourceNotFoundException(MEMBER_NOT_FOUND));
    }
}
