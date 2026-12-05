package me.yavor.issuetracker.data.services.section;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.section.Section;
import me.yavor.issuetracker.data.entities.section.SectionKeyHistory;
import me.yavor.issuetracker.data.entities.section.SectionMember;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.repositories.section.SectionKeyHistoryRepository;
import me.yavor.issuetracker.data.repositories.section.SectionMemberRepository;
import me.yavor.issuetracker.data.repositories.section.SectionRepository;
import me.yavor.issuetracker.data.repositories.workspace.RolePermissionKey;
import me.yavor.issuetracker.data.repositories.workspace.RolePermissionRepository;
import me.yavor.issuetracker.data.services.workspace.WorkspaceAccess;
import me.yavor.issuetracker.utils.exceptions.impl.business.ForbiddenException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The one place that decides whether a user may do something in a section. A person sees a section with
 * {@code workspace.sections.view} or with any role in the section; a section they cannot
 * see is reported as not found. Someone who sees it without a role of their own has the permissions of the
 * section's default role, and {@code workspace.sections.edit} adds the right to configure every section
 * (not to work on its issues).
 */
@Service
@RequiredArgsConstructor
public class SectionAccess {
    /** What {@code workspace.sections.edit} allows in every section. */
    private static final Set<String> CONFIGURATION = Set.of(
            PermissionKey.SECTION_SETTINGS_EDIT.key(),
            PermissionKey.SECTION_CATEGORIES_MANAGE.key(),
            PermissionKey.SECTION_STATUSES_MANAGE.key(),
            PermissionKey.SECTION_MEMBERS_MANAGE.key());

    private final SectionRepository sectionRepository;
    private final SectionKeyHistoryRepository sectionKeyHistoryRepository;
    private final SectionMemberRepository sectionMemberRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final WorkspaceAccess workspaceAccess;

    /** Throws unless the user sees the section and holds the permission in it. Call it before any read or write. */
    @Transactional(readOnly = true)
    public SectionPermissions require(UUID userId, UUID workspaceId, UUID sectionId, PermissionKey permission) {
        workspaceAccess.permissionsOf(userId, workspaceId);

        Section section = sectionRepository.findByIdAndWorkspaceId(sectionId, workspaceId)
                .orElseThrow(SectionAccess::notFound);

        return requireIn(userId, workspaceId, section, permission);
    }

    /** Like {@link #require}, for a section named by its key; an old key works too. */
    @Transactional(readOnly = true)
    public SectionPermissions requireByKey(UUID userId, UUID workspaceId, String key, PermissionKey permission) {
        workspaceAccess.permissionsOf(userId, workspaceId);

        Section section = findByKey(workspaceId, key).orElseThrow(SectionAccess::notFound);

        return requireIn(userId, workspaceId, section, permission);
    }

    /** The sections the user sees in the workspace, each with what they may do there. */
    @Transactional(readOnly = true)
    public List<SectionPermissions> visibleSections(UUID userId, UUID workspaceId) {
        return resolve(userId, workspaceId, sectionRepository.findByWorkspaceId(workspaceId));
    }

    /** The section with this current or earlier key, if the workspace has one. */
    @Transactional(readOnly = true)
    public Optional<Section> findByKey(UUID workspaceId, String key) {
        String wanted = key.strip().toUpperCase(Locale.ROOT);

        Optional<Section> current = sectionRepository.findByWorkspaceIdAndSectionKey(workspaceId, wanted);

        if (current.isPresent()) {
            return current;
        }

        return sectionKeyHistoryRepository.findByWorkspaceIdAndOldKey(workspaceId, wanted)
                .map(SectionKeyHistory::getSectionId)
                .flatMap(sectionId -> sectionRepository.findByIdAndWorkspaceId(sectionId, workspaceId));
    }

    /** Throws unless the user sees the section (no further permission needed). */
    @Transactional(readOnly = true)
    public SectionPermissions requireVisible(UUID userId, UUID workspaceId, UUID sectionId) {
        workspaceAccess.permissionsOf(userId, workspaceId);

        Section section = sectionRepository.findByIdAndWorkspaceId(sectionId, workspaceId)
                .orElseThrow(SectionAccess::notFound);

        return requireVisibleIn(userId, workspaceId, section);
    }

    /** Like {@link #requireVisible}, for a section named by its key; an old key works too. */
    @Transactional(readOnly = true)
    public SectionPermissions requireVisibleByKey(UUID userId, UUID workspaceId, String key) {
        workspaceAccess.permissionsOf(userId, workspaceId);

        Section section = findByKey(workspaceId, key).orElseThrow(SectionAccess::notFound);

        return requireVisibleIn(userId, workspaceId, section);
    }

    private SectionPermissions requireVisibleIn(UUID userId, UUID workspaceId, Section section) {
        return resolve(userId, workspaceId, List.of(section)).stream()
                .findFirst()
                .orElseThrow(SectionAccess::notFound);
    }

    private SectionPermissions requireIn(UUID userId, UUID workspaceId, Section section, PermissionKey permission) {
        SectionPermissions held = requireVisibleIn(userId, workspaceId, section);

        if (!held.keys().contains(permission.key())) {
            throw new ForbiddenException("You do not have permission to do this.");
        }

        return held;
    }

    private List<SectionPermissions> resolve(UUID userId, UUID workspaceId, List<Section> sections) {
        Set<String> workspaceKeys = workspaceAccess.permissionsOf(userId, workspaceId);

        Map<UUID, SectionMember> memberships = sectionMemberRepository.findByWorkspaceIdAndUserId(workspaceId, userId)
                .stream()
                .collect(Collectors.toMap(SectionMember::getSectionId, Function.identity()));

        Set<UUID> roleIds = new HashSet<>();
        memberships.values().forEach(membership -> roleIds.add(membership.getRoleId()));
        sections.forEach(section -> roleIds.add(section.getDefaultRoleId()));
        roleIds.remove(null);

        Map<UUID, Set<String>> keysByRole = roleIds.isEmpty()
                ? Map.of()
                : rolePermissionRepository.findKeysByRoleIds(roleIds).stream()
                        .collect(Collectors.groupingBy(RolePermissionKey::getRoleId,
                                Collectors.mapping(RolePermissionKey::getPermissionKey, Collectors.toSet())));

        return sections.stream()
                .map(section -> permissionsIn(section, workspaceKeys, memberships.get(section.getId()), keysByRole))
                .flatMap(Optional::stream)
                .toList();
    }

    private static Optional<SectionPermissions> permissionsIn(Section section, Set<String> workspaceKeys,
                                                              SectionMember membership,
                                                              Map<UUID, Set<String>> keysByRole) {
        UUID roleId = membership == null
                ? section.getDefaultRoleId()
                : membership.getRoleId();

        Set<String> roleKeys = keysByRole.getOrDefault(roleId, Set.of());

        boolean seesAll = workspaceKeys.contains(PermissionKey.WORKSPACE_SECTIONS_VIEW.key());
        // Any role in the section lets its holder see it: whoever was given a role there is meant to see it.
        if (!seesAll && membership == null) {
            return Optional.empty();
        }

        Set<String> keys = new HashSet<>(roleKeys);

        if (workspaceKeys.contains(PermissionKey.WORKSPACE_SECTIONS_EDIT.key())) {
            keys.addAll(CONFIGURATION);
        }

        return Optional.of(new SectionPermissions(section, keys, roleId));
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Section not found.");
    }
}
