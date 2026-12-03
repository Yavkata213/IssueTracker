package me.yavor.issuetracker.data.services.audit;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.audit.AuditLogPage;
import me.yavor.issuetracker.data.services.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** The audit log of a workspace. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/audit-log")
@RequiredArgsConstructor
public class AuditLogController {
    private final AuditLogReader auditLogReader;

    @GetMapping
    public AuditLogPage page(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                             @RequestParam(required = false) Long before,
                             @RequestParam(required = false) Integer limit) {
        return auditLogReader.workspacePage(AuthenticatedUser.idOf(token), workspaceId, before, limit);
    }
}
