package me.yavor.issuetracker.data.services.section;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.section.AddSectionMemberRequest;
import me.yavor.issuetracker.data.dtos.workspace.RoleMemberResponse;
import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;
import me.yavor.issuetracker.data.services.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Who is in a section. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/sections/{sectionId}")
@RequiredArgsConstructor
public class SectionMemberController {
    private final SectionMemberService sectionMemberService;

    @GetMapping("/member-candidates")
    public List<UserSummaryResponse> candidates(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                                @PathVariable UUID sectionId,
                                                @RequestParam(defaultValue = "") String search) {
        return sectionMemberService.candidates(AuthenticatedUser.idOf(token), workspaceId, sectionId, search);
    }

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.CREATED)
    public RoleMemberResponse add(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                  @PathVariable UUID sectionId, @Valid @RequestBody AddSectionMemberRequest body) {
        return sectionMemberService.add(AuthenticatedUser.idOf(token), workspaceId, sectionId, body.roleId(),
                body.userId());
    }

    @DeleteMapping("/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                       @PathVariable UUID sectionId, @PathVariable UUID userId) {
        sectionMemberService.remove(AuthenticatedUser.idOf(token), workspaceId, sectionId, userId);
    }
}
