package me.yavor.issuetracker.data.services.comment;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.CommentRequest;
import me.yavor.issuetracker.data.dtos.issue.CommentResponse;
import me.yavor.issuetracker.data.services.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** The comments of an issue. They are read with the issue (GET /issues/by-key/{key}). */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/sections/{sectionId}/issues/{issueId}/comments")
@RequiredArgsConstructor
public class IssueCommentController {
    private final IssueCommentService issueCommentService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse add(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                               @PathVariable UUID sectionId, @PathVariable UUID issueId,
                               @Valid @RequestBody CommentRequest body) {
        return issueCommentService.add(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, body.body(),
                body.parentCommentId());
    }

    @PatchMapping("/{commentId}")
    public CommentResponse edit(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                @PathVariable UUID sectionId, @PathVariable UUID issueId,
                                @PathVariable UUID commentId, @Valid @RequestBody CommentRequest body) {
        return issueCommentService.edit(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, commentId,
                body.body());
    }

    @DeleteMapping("/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                       @PathVariable UUID sectionId, @PathVariable UUID issueId, @PathVariable UUID commentId) {
        issueCommentService.delete(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, commentId);
    }
}
