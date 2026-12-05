package me.yavor.issuetracker.data.services.section;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.RoleDetailResponse;
import me.yavor.issuetracker.data.entities.section.Section;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.data.enums.SectionAuditAction;
import me.yavor.issuetracker.data.repositories.section.SectionMemberRepository;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.data.services.workspace.RoleInput;
import me.yavor.issuetracker.data.services.workspace.RoleWriter;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Creating, changing and deleting the roles of one section. Needs {@code section.members.manage}. */
@Service
@RequiredArgsConstructor
public class SectionRoleService {
    static final String NEEDS_MANAGER = "A section needs at least one member who can manage roles.";

    private final RoleRepository roleRepository;
    private final SectionMemberRepository sectionMemberRepository;
    private final RoleWriter roleWriter;
    private final SectionRoleDetails sectionRoleDetails;
    private final SectionAccess sectionAccess;
    private final LockedExecutor lockedExecutor;
    private final AuditLogService auditLogService;

    public RoleDetailResponse create(UUID userId, UUID workspaceId, UUID sectionId, String name, String description,
                                     List<String> permissionKeys) {
        String cleanName = RoleInput.requireName(name);
        String cleanDescription = RoleInput.cleanDescription(description);
        Set<PermissionKey> requested = RoleInput.requirePermissions(permissionKeys, RoleScope.SECTION);

        return lockedExecutor.executeInTransaction(Section.class, sectionId, () -> {
            sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.SECTION_MEMBERS_MANAGE);

            requireNameFree(workspaceId, sectionId, cleanName, null);

            Role role = roleWriter.create(workspaceId, sectionId, RoleScope.SECTION, cleanName, cleanDescription,
                    false, requested);

            auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.ROLE_CREATED,
                    AuditTargetType.ROLE, role.getId(), "name", null, cleanName);

            return sectionRoleDetails.of(role);
        });
    }

    /** Replaces name, description and permissions. Everyone holding the role has the new permissions at once. */
    public RoleDetailResponse update(UUID userId, UUID workspaceId, UUID sectionId, UUID roleId, String name,
                                     String description, List<String> permissionKeys) {
        String cleanName = RoleInput.requireName(name);
        String cleanDescription = RoleInput.cleanDescription(description);
        Set<PermissionKey> requested = RoleInput.requirePermissions(permissionKeys, RoleScope.SECTION);

        return lockedExecutor.executeInTransaction(Section.class, sectionId, () -> {
            sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.SECTION_MEMBERS_MANAGE);

            Role role = requireRole(workspaceId, sectionId, roleId);

            requireNameFree(workspaceId, sectionId, cleanName, roleId);

            if (!role.getName().equals(cleanName)) {
                auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.ROLE_UPDATED,
                        AuditTargetType.ROLE, roleId, "name", role.getName(), cleanName);
            }

            if (!Objects.equals(role.getDescription(), cleanDescription)) {
                auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.ROLE_UPDATED,
                        AuditTargetType.ROLE, roleId, "description", null, null);
            }

            Map<String, Object> changes = roleWriter.replacePermissions(roleId, RoleScope.SECTION, requested);

            changes.forEach((field, keys) -> auditLogService.sectionEvent(workspaceId, sectionId, userId,
                    SectionAuditAction.ROLE_UPDATED, AuditTargetType.ROLE, roleId, field, null, keys));

            role.setName(cleanName);
            role.setDescription(cleanDescription);

            roleRepository.saveAndFlush(role);

            requireManagerLeft(sectionId, requested);

            return sectionRoleDetails.of(role);
        });
    }

    /** Refused for the built-in Member role (the section's default) and for roles that still have members. */
    public void delete(UUID userId, UUID workspaceId, UUID sectionId, UUID roleId) {
        lockedExecutor.runInTransaction(Section.class, sectionId, () -> {
            sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.SECTION_MEMBERS_MANAGE);

            Role role = requireRole(workspaceId, sectionId, roleId);

            if (role.isSystem()) {
                throw new InvalidInputException("Built-in roles cannot be deleted.");
            }

            if (sectionMemberRepository.existsBySectionIdAndRoleId(sectionId, roleId)) {
                throw new InvalidInputException("This role still has members. Move them to another role first.");
            }

            roleRepository.delete(role);
            roleRepository.flush();

            auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.ROLE_DELETED,
                    AuditTargetType.ROLE, roleId, "name", role.getName(), null);
        });
    }

    private Role requireRole(UUID workspaceId, UUID sectionId, UUID roleId) {
        return roleRepository.findByIdAndWorkspaceIdAndSectionId(roleId, workspaceId, sectionId)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found."));
    }

    private void requireNameFree(UUID workspaceId, UUID sectionId, String name, UUID ownRoleId) {
        boolean taken = roleRepository.findByWorkspaceIdAndSectionIdOrderById(workspaceId, sectionId).stream()
                .anyMatch(other -> !other.getId().equals(ownRoleId) && other.getName().equalsIgnoreCase(name));

        if (taken) {
            throw new InvalidInputException("A role with this name already exists.", "name");
        }
    }

    /** A role that stops granting the permission must not leave the section without anyone who has it. */
    private void requireManagerLeft(UUID sectionId, Set<PermissionKey> granted) {
        if (granted.contains(PermissionKey.SECTION_MEMBERS_MANAGE)) {
            return;
        }

        if (sectionMemberRepository.countHolders(sectionId, PermissionKey.SECTION_MEMBERS_MANAGE.key()) == 0) {
            throw new InvalidInputException(NEEDS_MANAGER);
        }
    }
}
