package me.yavor.issuetracker.data.services.workspace;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.AssignRoleRequest;
import me.yavor.issuetracker.data.dtos.workspace.RoleMemberResponse;
import me.yavor.issuetracker.data.dtos.workspace.WorkspaceMemberPageResponse;
import me.yavor.issuetracker.data.enums.MemberStatusFilter;
import me.yavor.issuetracker.data.services.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** The members of a workspace. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/members")
@RequiredArgsConstructor
public class WorkspaceMemberController {
    private final WorkspaceMemberService workspaceMemberService;
    private final WorkspaceRoleMemberService workspaceRoleMemberService;

    @GetMapping
    public WorkspaceMemberPageResponse page(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                            @RequestParam(defaultValue = "") String search,
                                            @RequestParam(required = false) UUID roleId,
                                            @RequestParam(required = false) UUID sectionId,
                                            @RequestParam(defaultValue = "ALL") MemberStatusFilter status,
                                            @RequestParam(defaultValue = "name") String sort,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "25") int size) {
        return workspaceMemberService.page(AuthenticatedUser.idOf(token), workspaceId, search, roleId, sectionId,
                status, sort, page, size);
    }

    @PutMapping("/{userId}/role")
    public RoleMemberResponse assignRole(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                         @PathVariable UUID userId, @Valid @RequestBody AssignRoleRequest body,
                                         HttpServletRequest request) {
        return workspaceRoleMemberService.assign(AuthenticatedUser.idOf(token), workspaceId, body.roleId(), userId,
                request.getRemoteAddr());
    }
}
