package me.yavor.issuetracker.data.services.section;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.section.SectionResponse;
import me.yavor.issuetracker.data.dtos.section.SidebarSectionResponse;
import me.yavor.issuetracker.data.entities.section.Section;
import me.yavor.issuetracker.data.entities.section.SectionMember;
import me.yavor.issuetracker.data.entities.section.SectionPin;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.entities.workspace.Workspace;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.data.enums.WorkspaceAuditAction;
import me.yavor.issuetracker.data.repositories.section.SectionMemberRepository;
import me.yavor.issuetracker.data.repositories.section.SectionPinRepository;
import me.yavor.issuetracker.data.repositories.section.SectionRepository;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.data.services.workspace.RoleWriter;
import me.yavor.issuetracker.data.services.workspace.WorkspaceAccess;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Creating sections, listing the ones the user sees and pinning them to the sidebar. */
@Service
@RequiredArgsConstructor
public class SectionService {
    private final SectionRepository sectionRepository;
    private final SectionMemberRepository sectionMemberRepository;
    private final SectionPinRepository sectionPinRepository;
    private final RoleRepository roleRepository;
    private final RoleWriter roleWriter;
    private final SectionKeys sectionKeys;
    private final SectionAccess sectionAccess;
    private final WorkspaceAccess workspaceAccess;
    private final LockedExecutor lockedExecutor;
    private final AuditLogService auditLogService;

    /** The sections the user sees, by name, with their pin and the name of the role they have in each. */
    @Transactional(readOnly = true)
    public List<SidebarSectionResponse> list(UUID userId, UUID workspaceId) {
        List<SectionPermissions> visible = sectionAccess.visibleSections(userId, workspaceId);

        Set<UUID> pinned = sectionPinRepository.findByWorkspaceIdAndUserId(workspaceId, userId).stream()
                .map(SectionPin::getSectionId)
                .collect(Collectors.toSet());

        Set<UUID> roleIds = visible.stream()
                .map(SectionPermissions::roleId)
                .collect(Collectors.toSet());

        Map<UUID, String> roleNames = roleRepository.findByIdInAndWorkspaceIdIn(roleIds, Set.of(workspaceId)).stream()
                .collect(Collectors.toMap(Role::getId, Role::getName));

        return visible.stream()
                .map(access -> SidebarSectionResponse.of(access.section(), pinned.contains(access.section().getId()),
                        roleNames.getOrDefault(access.roleId(), "")))
                .sorted(Comparator.comparing(SidebarSectionResponse::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Creates a section. It starts with the section role Member (what the people who see the section but
     * have no role of their own may do) and the role Admin, held by the creator; there are no statuses yet.
     * Needs {@code workspace.sections.create}.
     */
    public SectionResponse create(UUID userId, UUID workspaceId, String name, String key, String icon,
                                  String description, String clientIp) {
        String cleanName = SectionInput.requireName(name);
        String cleanKey = SectionInput.requireKey(key);
        String cleanIcon = SectionInput.requireIcon(icon);
        String cleanDescription = SectionInput.cleanDescription(description);

        return lockedExecutor.executeInTransaction(Workspace.class, workspaceId, () -> {
            workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_SECTIONS_CREATE);

            sectionKeys.requireFree(workspaceId, cleanKey, null);

            Section section = new Section();
            section.setWorkspaceId(workspaceId);
            section.setName(cleanName);
            section.setSectionKey(cleanKey);
            section.setIcon(cleanIcon);
            section.setDescription(cleanDescription);
            section.setCreatedBy(userId);

            sectionRepository.saveAndFlush(section);

            Role memberRole = roleWriter.create(workspaceId, section.getId(), RoleScope.SECTION,
                    DefaultSectionRoles.MEMBER_NAME, DefaultSectionRoles.MEMBER_DESCRIPTION, true,
                    DefaultSectionRoles.memberPermissions());

            Role adminRole = roleWriter.create(workspaceId, section.getId(), RoleScope.SECTION,
                    DefaultSectionRoles.ADMIN_NAME, DefaultSectionRoles.ADMIN_DESCRIPTION, false,
                    DefaultSectionRoles.adminPermissions());

            section.setDefaultRoleId(memberRole.getId());
            sectionRepository.saveAndFlush(section);

            SectionMember creator = new SectionMember();
            creator.setWorkspaceId(workspaceId);
            creator.setSectionId(section.getId());
            creator.setUserId(userId);
            creator.setRoleId(adminRole.getId());

            sectionMemberRepository.save(creator);

            auditLogService.workspaceEvent(workspaceId, userId, WorkspaceAuditAction.SECTION_CREATED,
                    AuditTargetType.SECTION, section.getId(), clientIp,
                    Map.of("name", cleanName, "key", cleanKey));

            return SectionResponse.of(section);
        });
    }

    /** Pins or unpins the section for the signed-in user only. Doing it twice changes nothing. */
    @Transactional
    public void setPinned(UUID userId, UUID workspaceId, UUID sectionId, boolean pinned) {
        sectionAccess.requireVisible(userId, workspaceId, sectionId);

        if (pinned) {
            sectionPinRepository.pin(workspaceId, sectionId, userId);
        } else {
            sectionPinRepository.unpin(sectionId, userId);
        }
    }
}
