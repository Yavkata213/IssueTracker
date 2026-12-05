package me.yavor.issuetracker.data.services.section;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.section.CategoryResponse;
import me.yavor.issuetracker.data.entities.section.Category;
import me.yavor.issuetracker.data.entities.section.Section;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.SectionAuditAction;
import me.yavor.issuetracker.data.repositories.section.CategoryRepository;
import me.yavor.issuetracker.data.repositories.section.IssueCount;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/** The categories of a section. Changing them needs {@code section.categories.manage}. */
@Service
@RequiredArgsConstructor
public class SectionCategoryService {
    private final CategoryRepository categoryRepository;
    private final SectionAccess sectionAccess;
    private final LockedExecutor lockedExecutor;
    private final AuditLogService auditLogService;

    /** The categories of the section by name, each with its number of issues. The caller checks access. */
    @Transactional(readOnly = true)
    public List<CategoryResponse> list(UUID workspaceId, UUID sectionId) {
        Map<UUID, Long> counts = categoryRepository.countIssues(sectionId).stream()
                .collect(Collectors.toMap(IssueCount::getId, IssueCount::getIssues));

        return categoryRepository.findBySectionIdAndWorkspaceIdOrderByNameAscIdAsc(sectionId, workspaceId).stream()
                .map(category -> CategoryResponse.of(category, counts.getOrDefault(category.getId(), 0L)))
                .toList();
    }

    public CategoryResponse create(UUID userId, UUID workspaceId, UUID sectionId, String name, String description,
                                   String color, boolean showOnCards, boolean archived) {
        String cleanName = SectionItemInput.requireName(name);
        String cleanDescription = SectionItemInput.cleanDescription(description);
        String cleanColor = SectionItemInput.requireColor(color);

        return lockedExecutor.executeInTransaction(Section.class, sectionId, () -> {
            requireAccess(userId, workspaceId, sectionId);

            requireNameFree(workspaceId, sectionId, cleanName, null);

            Category category = new Category();
            category.setWorkspaceId(workspaceId);
            category.setSectionId(sectionId);
            category.setName(cleanName);
            category.setDescription(cleanDescription);
            category.setColor(cleanColor);
            category.setShowOnCards(showOnCards);
            category.setArchived(archived);

            categoryRepository.saveAndFlush(category);

            auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.CATEGORY_CREATED,
                    AuditTargetType.CATEGORY, category.getId(), "name", null, cleanName);

            return CategoryResponse.of(category, 0);
        });
    }

    public CategoryResponse update(UUID userId, UUID workspaceId, UUID sectionId, UUID categoryId, String name,
                                   String description, String color, boolean showOnCards, boolean archived) {
        String cleanName = SectionItemInput.requireName(name);
        String cleanDescription = SectionItemInput.cleanDescription(description);
        String cleanColor = SectionItemInput.requireColor(color);

        return lockedExecutor.executeInTransaction(Section.class, sectionId, () -> {
            requireAccess(userId, workspaceId, sectionId);

            Category category = requireCategory(workspaceId, sectionId, categoryId);
            requireNameFree(workspaceId, sectionId, cleanName, categoryId);

            recordChange(userId, category, "name", category.getName(), cleanName);
            recordChange(userId, category, "color", category.getColor(), cleanColor);
            recordChange(userId, category, "showOnCards", category.isShowOnCards(), showOnCards);
            recordChange(userId, category, "isArchived", category.isArchived(), archived);

            if (!Objects.equals(category.getDescription(), cleanDescription)) {
                recordChange(userId, category, "description", null, null);
            }

            category.setName(cleanName);
            category.setDescription(cleanDescription);
            category.setColor(cleanColor);
            category.setShowOnCards(showOnCards);
            category.setArchived(archived);

            categoryRepository.saveAndFlush(category);

            return categoryResponse(sectionId, category);
        });
    }

    /** Removes the category from every issue that carries it (the database cascades). */
    public void delete(UUID userId, UUID workspaceId, UUID sectionId, UUID categoryId) {
        lockedExecutor.runInTransaction(Section.class, sectionId, () -> {
            requireAccess(userId, workspaceId, sectionId);

            Category category = requireCategory(workspaceId, sectionId, categoryId);

            categoryRepository.delete(category);
            categoryRepository.flush();

            auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.CATEGORY_DELETED,
                    AuditTargetType.CATEGORY, categoryId, "name", category.getName(), null);
        });
    }

    private void requireAccess(UUID userId, UUID workspaceId, UUID sectionId) {
        sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.SECTION_CATEGORIES_MANAGE);
    }

    private Category requireCategory(UUID workspaceId, UUID sectionId, UUID categoryId) {
        return categoryRepository.findByIdAndSectionIdAndWorkspaceId(categoryId, sectionId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found."));
    }

    private void requireNameFree(UUID workspaceId, UUID sectionId, String name, UUID ownId) {
        boolean taken = categoryRepository.findBySectionIdAndWorkspaceIdOrderByNameAscIdAsc(sectionId, workspaceId)
                .stream()
                .anyMatch(other -> !other.getId().equals(ownId) && other.getName().equalsIgnoreCase(name));

        if (taken) {
            throw new InvalidInputException("A category with this name already exists in this section.", "name");
        }
    }

    private CategoryResponse categoryResponse(UUID sectionId, Category category) {
        long issues = categoryRepository.countIssues(sectionId).stream()
                .filter(count -> count.getId().equals(category.getId()))
                .mapToLong(IssueCount::getIssues)
                .sum();

        return CategoryResponse.of(category, issues);
    }

    private void recordChange(UUID userId, Category category, String field, Object before, Object after) {
        if (Objects.equals(before, after)) {
            return;
        }

        auditLogService.sectionEvent(category.getWorkspaceId(), category.getSectionId(), userId,
                SectionAuditAction.CATEGORY_UPDATED, AuditTargetType.CATEGORY, category.getId(), field, before, after);
    }
}
