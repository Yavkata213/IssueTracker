package me.yavor.issuetracker.data.services.section;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.section.StatusResponse;
import me.yavor.issuetracker.data.entities.section.Section;
import me.yavor.issuetracker.data.entities.section.Status;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.SectionAuditAction;
import me.yavor.issuetracker.data.repositories.section.IssueCount;
import me.yavor.issuetracker.data.repositories.section.StatusRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** The statuses (board columns) of a section. Changing them needs {@code section.statuses.manage}. */
@Service
@RequiredArgsConstructor
public class SectionStatusService {
    private final StatusRepository statusRepository;
    private final SectionAccess sectionAccess;
    private final LockedExecutor lockedExecutor;
    private final AuditLogService auditLogService;

    /** The statuses of the section in board order, each with its number of issues. The caller checks access. */
    @Transactional(readOnly = true)
    public List<StatusResponse> list(UUID workspaceId, UUID sectionId) {
        Map<UUID, Long> counts = statusRepository.countIssues(sectionId).stream()
                .collect(Collectors.toMap(IssueCount::getId, IssueCount::getIssues));

        return statusRepository.findBySectionIdAndWorkspaceIdOrderByPositionAscIdAsc(sectionId, workspaceId).stream()
                .map(status -> StatusResponse.of(status, counts.getOrDefault(status.getId(), 0L)))
                .toList();
    }

    /** Adds a status at the end of the board. */
    public StatusResponse create(UUID userId, UUID workspaceId, UUID sectionId, String name, String color) {
        String cleanName = SectionItemInput.requireName(name);
        String cleanColor = SectionItemInput.requireColor(color);

        return lockedExecutor.executeInTransaction(Section.class, sectionId, () -> {
            requireAccess(userId, workspaceId, sectionId);

            List<Status> existing = currentStatuses(workspaceId, sectionId);
            requireNameFree(existing, cleanName, null);

            Status status = new Status();
            status.setWorkspaceId(workspaceId);
            status.setSectionId(sectionId);
            status.setName(cleanName);
            status.setColor(cleanColor);
            status.setPosition(existing.size());

            statusRepository.saveAndFlush(status);

            auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.STATUS_CREATED,
                    AuditTargetType.STATUS, status.getId(), "name", null, cleanName);

            return StatusResponse.of(status, 0);
        });
    }

    public StatusResponse update(UUID userId, UUID workspaceId, UUID sectionId, UUID statusId, String name,
                                 String color) {
        String cleanName = SectionItemInput.requireName(name);
        String cleanColor = SectionItemInput.requireColor(color);

        return lockedExecutor.executeInTransaction(Section.class, sectionId, () -> {
            requireAccess(userId, workspaceId, sectionId);

            List<Status> existing = currentStatuses(workspaceId, sectionId);
            Status status = requireStatus(existing, statusId);
            requireNameFree(existing, cleanName, statusId);

            recordChange(userId, status, "name", status.getName(), cleanName);
            recordChange(userId, status, "color", status.getColor(), cleanColor);

            status.setName(cleanName);
            status.setColor(cleanColor);

            statusRepository.saveAndFlush(status);

            return StatusResponse.of(status, issueCountOf(sectionId, statusId));
        });
    }

    /** Refused while issues are in the status: they have to be moved first. The columns after it move up. */
    public void delete(UUID userId, UUID workspaceId, UUID sectionId, UUID statusId) {
        lockedExecutor.runInTransaction(Section.class, sectionId, () -> {
            requireAccess(userId, workspaceId, sectionId);

            List<Status> existing = currentStatuses(workspaceId, sectionId);
            Status status = requireStatus(existing, statusId);

            if (issueCountOf(sectionId, statusId) > 0) {
                throw new InvalidInputException("This status still has issues. Move them to another status first.");
            }

            statusRepository.delete(status);
            statusRepository.flush();

            int position = 0;

            for (Status remaining : existing) {
                if (!remaining.getId().equals(statusId)) {
                    remaining.setPosition(position++);
                }
            }

            statusRepository.flush();

            auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.STATUS_DELETED,
                    AuditTargetType.STATUS, statusId, "name", status.getName(), null);
        });
    }

    /** The first id becomes the leftmost column. The list must name every status of the section exactly once. */
    public List<StatusResponse> reorder(UUID userId, UUID workspaceId, UUID sectionId, List<UUID> orderedStatusIds) {
        return lockedExecutor.executeInTransaction(Section.class, sectionId, () -> {
            requireAccess(userId, workspaceId, sectionId);

            List<Status> existing = currentStatuses(workspaceId, sectionId);

            Set<UUID> known = existing.stream()
                    .map(Status::getId)
                    .collect(Collectors.toSet());

            if (orderedStatusIds.size() != existing.size() || !known.equals(new HashSet<>(orderedStatusIds))) {
                throw new InvalidInputException("The status order is not valid.");
            }

            boolean changed = false;

            for (int position = 0; position < orderedStatusIds.size(); position++) {
                Status status = requireStatus(existing, orderedStatusIds.get(position));

                if (status.getPosition() != position) {
                    status.setPosition(position);
                    changed = true;
                }
            }

            if (changed) {
                statusRepository.flush();

                auditLogService.sectionEvent(workspaceId, sectionId, userId, SectionAuditAction.STATUS_REORDERED,
                        AuditTargetType.SECTION, sectionId);
            }

            return list(workspaceId, sectionId);
        });
    }

    private void requireAccess(UUID userId, UUID workspaceId, UUID sectionId) {
        sectionAccess.require(userId, workspaceId, sectionId, PermissionKey.SECTION_STATUSES_MANAGE);
    }

    private List<Status> currentStatuses(UUID workspaceId, UUID sectionId) {
        return statusRepository.findBySectionIdAndWorkspaceIdOrderByPositionAscIdAsc(sectionId, workspaceId);
    }

    private long issueCountOf(UUID sectionId, UUID statusId) {
        return statusRepository.countIssues(sectionId).stream()
                .filter(count -> count.getId().equals(statusId))
                .mapToLong(IssueCount::getIssues)
                .sum();
    }

    private static Status requireStatus(List<Status> statuses, UUID statusId) {
        return statuses.stream()
                .filter(status -> status.getId().equals(statusId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Status not found."));
    }

    private static void requireNameFree(List<Status> statuses, String name, UUID ownId) {
        boolean taken = statuses.stream()
                .anyMatch(other -> !other.getId().equals(ownId) && other.getName().equalsIgnoreCase(name));

        if (taken) {
            throw new InvalidInputException("A status with this name already exists in this section.", "name");
        }
    }

    private void recordChange(UUID userId, Status status, String field, String before, String after) {
        if (Objects.equals(before, after)) {
            return;
        }

        auditLogService.sectionEvent(status.getWorkspaceId(), status.getSectionId(), userId,
                SectionAuditAction.STATUS_UPDATED, AuditTargetType.STATUS, status.getId(), field, before, after);
    }
}
