package me.yavor.issuetracker.data.services.section;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.RoleMemberResponse;
import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;
import me.yavor.issuetracker.data.entities.section.Section;
import me.yavor.issuetracker.data.entities.section.SectionMember;
import me.yavor.issuetracker.data.entities.section.SectionMemberId;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.entities.workspace.WorkspaceMemberId;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.MemberStatus;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.SectionAuditAction;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.data.repositories.section.SectionMemberRepository;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceMemberRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.data.services.workspace.SearchText;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Who is in a section and with which section role. */
@Service
@RequiredArgsConstructor
public class SectionMemberService {
    /** The most people offered when searching for someone to add. */
    static final int MAX_CANDIDATES = 20;
    private static final String MEMBER_NOT_FOUND = "Member not found.";

    private final SectionMemberRepository sectionMemberRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final SectionAccess sectionAccess;
    private final LockedExecutor lockedExecutor;
    private final AuditLogService auditLogService;

    /** The people who hold the role in the section, in the order they were added. Needs {@code section.settings.edit}. */
    @Transactional(readOnly = true)
    public List<RoleMemberResponse> list(UUID userId, UUID workspaceId, UUID sectionId, UUID roleId) {
        sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.SECTION_SETTINGS_EDIT);

        requireRole(workspaceId, sectionId, roleId);

        return sectionMemberRepository.findHolders(sectionId, roleId).stream()
                .map(row -> new RoleMemberResponse(UserSummaryResponse.of(row), DateUtils.toInstant(row.getJoinedAt())))
                .toList();
    }

    /** Active workspace members who are not in the section yet. Needs {@code section.members.manage}. */
    @Transactional(readOnly = true)
    public List<UserSummaryResponse> candidates(UUID userId, UUID workspaceId, UUID sectionId, String search) {
        sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.SECTION_MEMBERS_MANAGE);

        return sectionMemberRepository.findCandidates(workspaceId, sectionId, MemberStatus.ACTIVE,
                        SearchText.likePattern(search), PageRequest.of(0, MAX_CANDIDATES)).stream()
                .map(UserSummaryResponse::of)
                .toList();
    }

    /** Adds an active member of the workspace to the section. Needs {@code section.members.manage}. */
    public RoleMemberResponse add(UUID userId, UUID workspaceId, UUID sectionId, UUID roleId, UUID targetUserId) {
        return lockedExecutor.executeInTransaction(Section.class, sectionId, () -> {
            sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.SECTION_MEMBERS_MANAGE);

            requireRole(workspaceId, sectionId, roleId);

            requireActiveWorkspaceMember(workspaceId, targetUserId);

            if (sectionMemberRepository.existsById(new SectionMemberId(sectionId, targetUserId))) {
                throw new InvalidInputException("This person is already in the section.");
            }

            SectionMember member = new SectionMember();
            member.setWorkspaceId(workspaceId);
            member.setSectionId(sectionId);
            member.setUserId(targetUserId);
            member.setRoleId(roleId);

            sectionMemberRepository.saveAndFlush(member);

            auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.MEMBER_ADDED,
                    AuditTargetType.MEMBER, targetUserId);

            UserSummaryResponse user = userRepository.findById(targetUserId)
                    .map(account -> new UserSummaryResponse(account.getId(), account.getEmail(),
                            account.getDisplayName(), account.getAvatarUrl()))
                    .orElseThrow(() -> new ResourceNotFoundException(MEMBER_NOT_FOUND));

            return new RoleMemberResponse(user, DateUtils.toInstant(member.getAddedAt()));
        });
    }

    /**
     * Takes the person out of the section. Refused when nobody who can manage roles would be left.
     * Needs {@code section.members.manage}.
     */
    public void remove(UUID userId, UUID workspaceId, UUID sectionId, UUID targetUserId) {
        lockedExecutor.runInTransaction(Section.class, sectionId, () -> {
            sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.SECTION_MEMBERS_MANAGE);

            SectionMember member = sectionMemberRepository.findById(new SectionMemberId(sectionId, targetUserId))
                    .orElseThrow(() -> new ResourceNotFoundException(MEMBER_NOT_FOUND));

            sectionMemberRepository.delete(member);
            sectionMemberRepository.flush();

            if (sectionMemberRepository.countHolders(sectionId, PermissionKey.SECTION_MEMBERS_MANAGE.key()) == 0) {
                throw new InvalidInputException(SectionRoleService.NEEDS_MANAGER);
            }

            auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.MEMBER_REMOVED,
                    AuditTargetType.MEMBER, targetUserId);
        });
    }

    private Role requireRole(UUID workspaceId, UUID sectionId, UUID roleId) {
        return roleRepository.findByIdAndWorkspaceIdAndSectionId(roleId, workspaceId, sectionId)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found."));
    }

    private void requireActiveWorkspaceMember(UUID workspaceId, UUID targetUserId) {
        boolean active = workspaceMemberRepository.findById(new WorkspaceMemberId(workspaceId, targetUserId))
                .filter(member -> member.getStatus() == MemberStatus.ACTIVE)
                .isPresent();

        if (!active) {
            throw new ResourceNotFoundException(MEMBER_NOT_FOUND);
        }
    }
}
