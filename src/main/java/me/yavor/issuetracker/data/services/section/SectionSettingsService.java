package me.yavor.issuetracker.data.services.section;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.section.SectionResponse;
import me.yavor.issuetracker.data.dtos.section.SectionSettingsResponse;
import me.yavor.issuetracker.data.dtos.workspace.PermissionResponse;
import me.yavor.issuetracker.data.entities.section.Section;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.data.enums.SectionAuditAction;
import me.yavor.issuetracker.data.repositories.section.SectionRepository;
import me.yavor.issuetracker.data.repositories.workspace.PermissionRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** The General tab of the section settings, and the data of the whole settings page. Needs {@code section.settings.edit}. */
@Service
@RequiredArgsConstructor
public class SectionSettingsService {
    private final SectionRepository sectionRepository;
    private final PermissionRepository permissionRepository;
    private final SectionAccess sectionAccess;
    private final SectionKeys sectionKeys;
    private final SectionRoleDetails sectionRoleDetails;
    private final SectionCategoryService sectionCategoryService;
    private final LockedExecutor lockedExecutor;
    private final AuditLogService auditLogService;

    /** The settings of the section with this current or earlier key. */
    @Transactional(readOnly = true)
    public SectionSettingsResponse get(UUID userId, UUID workspaceId, String key) {
        SectionPermissions access = sectionAccess.requireByKey(userId, workspaceId, key,
                PermissionKey.SECTION_SETTINGS_EDIT);

        Section section = access.section();

        List<PermissionResponse> catalog = permissionRepository.findByScopeOrderBySortOrder(RoleScope.SECTION).stream()
                .map(PermissionResponse::of)
                .toList();

        return new SectionSettingsResponse(SectionResponse.of(section), access.keys().stream().sorted().toList(),
                sectionRoleDetails.listFor(workspaceId, section.getId()), catalog,
                sectionCategoryService.list(workspaceId, section.getId()));
    }

    /**
     * Changes name, key, icon and description. A new key renames the issue ids; the old key stays reserved
     * for this section, so old links keep working.
     */
    public SectionResponse update(UUID userId, UUID workspaceId, UUID sectionId, String name, String key,
                                  String icon, String description) {
        String cleanName = SectionInput.requireName(name);
        String cleanKey = SectionInput.requireKey(key);
        String cleanIcon = SectionInput.requireIcon(icon);
        String cleanDescription = SectionInput.cleanDescription(description);

        return lockedExecutor.executeInTransaction(Section.class, sectionId, () -> {
            Section section = sectionAccess
                    .require(userId, workspaceId, sectionId, PermissionKey.SECTION_SETTINGS_EDIT)
                    .section();

            sectionKeys.requireFree(workspaceId, cleanKey, sectionId);

            recordChanges(userId, section, cleanName, cleanKey, cleanIcon, cleanDescription);

            if (!section.getSectionKey().equals(cleanKey)) {
                sectionKeys.recordChange(section, cleanKey);
            }

            section.setName(cleanName);
            section.setSectionKey(cleanKey);
            section.setIcon(cleanIcon);
            section.setDescription(cleanDescription);

            sectionRepository.saveAndFlush(section);

            return SectionResponse.of(section);
        });
    }

    /** One audit entry per changed field. The description is long user content, so only the fact that it changed is kept. */
    private void recordChanges(UUID userId, Section section, String name, String key, String icon, String description) {
        recordChange(userId, section, "name", section.getName(), name);
        recordChange(userId, section, "key", section.getSectionKey(), key);
        recordChange(userId, section, "icon", section.getIcon(), icon);

        if (!Objects.equals(section.getDescription(), description)) {
            auditLogService.sectionEvent(section.getWorkspaceId(), section.getId(), userId,
                    SectionAuditAction.SECTION_UPDATED, AuditTargetType.SECTION, section.getId(), "description", null,
                    null);
        }
    }

    private void recordChange(UUID userId, Section section, String field, String before, String after) {
        if (before.equals(after)) {
            return;
        }

        auditLogService.sectionEvent(section.getWorkspaceId(), section.getId(), userId,
                SectionAuditAction.SECTION_UPDATED, AuditTargetType.SECTION, section.getId(), field, before, after);
    }
}
