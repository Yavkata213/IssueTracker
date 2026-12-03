package me.yavor.issuetracker.data.services.audit;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.audit.AuditEntryResponse;
import me.yavor.issuetracker.data.dtos.audit.AuditLogPage;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.repositories.workspace.AuditEntryRow;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceAuditLogRepository;
import me.yavor.issuetracker.data.services.workspace.WorkspaceAccess;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Reads the workspace audit log for the people allowed to see it. */
@Service
@RequiredArgsConstructor
public class AuditLogReader {
    static final int DEFAULT_PAGE_SIZE = 50;
    static final int MAX_PAGE_SIZE = 100;

    private final WorkspaceAuditLogRepository workspaceAuditLogRepository;
    private final WorkspaceAccess workspaceAccess;

    /**
     * One page of the workspace log, newest first. Needs {@code workspace.sections.audit.view}.
     *
     * @param before only entries with a smaller id are returned; null starts at the newest
     * @param limit  entries per page, 1 to {@value #MAX_PAGE_SIZE}; null means {@value #DEFAULT_PAGE_SIZE}
     */
    @Transactional(readOnly = true)
    public AuditLogPage workspacePage(UUID userId, UUID workspaceId, Long before, Integer limit) {
        int size = limit == null
                ? DEFAULT_PAGE_SIZE
                : limit;

        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidInputException("The page size must be between 1 and %d.".formatted(MAX_PAGE_SIZE), "limit");
        }

        if (before != null && before < 1) {
            throw new InvalidInputException("The position is not valid.", "before");
        }

        workspaceAccess.require(userId, workspaceId, PermissionKey.WORKSPACE_SECTIONS_AUDIT_VIEW);

        // One extra row tells whether an older page exists.
        List<AuditEntryRow> rows = workspaceAuditLogRepository.findPage(workspaceId,
                before == null
                        ? Long.MAX_VALUE
                        : before, PageRequest.of(0, size + 1));

        boolean more = rows.size() > size;

        List<AuditEntryRow> page = more
                ? rows.subList(0, size)
                : rows;

        return new AuditLogPage(page.stream().map(AuditEntryResponse::of).toList(),
                more
                        ? page.getLast().getId()
                        : null);
    }
}
