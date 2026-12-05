package me.yavor.issuetracker.data.services.issue;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.BoardResponse;
import me.yavor.issuetracker.data.dtos.issue.CreateIssueRequest;
import me.yavor.issuetracker.data.dtos.issue.IssueDetailResponse;
import me.yavor.issuetracker.data.dtos.issue.IssueListItemResponse;
import me.yavor.issuetracker.data.dtos.issue.MoveIssueRequest;
import me.yavor.issuetracker.data.services.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

/** The board of a section and its issues. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}")
@RequiredArgsConstructor
public class IssueController {
    private final BoardService boardService;
    private final IssueService issueService;
    private final IssueUpdateService issueUpdateService;

    @GetMapping("/sections/by-key/{sectionKey}/board")
    public BoardResponse board(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                               @PathVariable String sectionKey) {
        return boardService.get(AuthenticatedUser.idOf(token), workspaceId, sectionKey);
    }

    @GetMapping("/issues/by-key/{issueKey}")
    public IssueDetailResponse detail(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                      @PathVariable String issueKey) {
        return issueService.detail(AuthenticatedUser.idOf(token), workspaceId, issueKey);
    }

    @PostMapping("/sections/{sectionId}/issues")
    @ResponseStatus(HttpStatus.CREATED)
    public IssueListItemResponse create(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                        @PathVariable UUID sectionId, @Valid @RequestBody CreateIssueRequest body) {
        return issueService.create(AuthenticatedUser.idOf(token), workspaceId, sectionId, body.statusId(),
                body.title());
    }

    /** Only the fields that are in the body are changed; the body is read as JSON so that "absent" and null differ. */
    @PatchMapping("/sections/{sectionId}/issues/{issueId}")
    public IssueDetailResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                      @PathVariable UUID sectionId, @PathVariable UUID issueId,
                                      @RequestBody JsonNode body) {
        return issueUpdateService.update(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, body);
    }

    @PatchMapping("/sections/{sectionId}/issues/{issueId}/board-position")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void move(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                     @PathVariable UUID sectionId, @PathVariable UUID issueId,
                     @Valid @RequestBody MoveIssueRequest body) {
        issueService.move(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, body.statusId(),
                body.boardPosition());
    }

    @PutMapping("/sections/{sectionId}/issues/{issueId}/completion")
    public IssueDetailResponse complete(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                        @PathVariable UUID sectionId, @PathVariable UUID issueId) {
        return issueService.setCompleted(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, true);
    }

    @DeleteMapping("/sections/{sectionId}/issues/{issueId}/completion")
    public IssueDetailResponse reopen(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                      @PathVariable UUID sectionId, @PathVariable UUID issueId) {
        return issueService.setCompleted(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, false);
    }
}
