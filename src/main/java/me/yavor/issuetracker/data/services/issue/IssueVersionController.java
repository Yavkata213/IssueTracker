package me.yavor.issuetracker.data.services.issue;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.DescriptionVersionDetailResponse;
import me.yavor.issuetracker.data.dtos.issue.DescriptionVersionPageResponse;
import me.yavor.issuetracker.data.services.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

/** The version history of the description of an issue. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/sections/{sectionId}/issues/{issueId}/description-versions")
@RequiredArgsConstructor
public class IssueVersionController {
    private final IssueVersionService issueVersionService;

    @GetMapping
    public DescriptionVersionPageResponse list(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                               @PathVariable UUID sectionId, @PathVariable UUID issueId,
                                               @RequestParam(required = false) Instant before,
                                               @RequestParam(required = false) Integer limit) {
        return issueVersionService.list(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, before, limit);
    }

    @GetMapping("/{versionId}")
    public DescriptionVersionDetailResponse get(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                                @PathVariable UUID sectionId, @PathVariable UUID issueId,
                                                @PathVariable UUID versionId) {
        return issueVersionService.get(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, versionId);
    }

    @PostMapping("/{versionId}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restore(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                        @PathVariable UUID sectionId, @PathVariable UUID issueId, @PathVariable UUID versionId) {
        issueVersionService.restore(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, versionId);
    }
}
