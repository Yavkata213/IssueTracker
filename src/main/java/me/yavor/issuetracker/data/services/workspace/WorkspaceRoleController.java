package me.yavor.issuetracker.data.services.workspace;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.RoleDetailResponse;
import me.yavor.issuetracker.data.dtos.workspace.RoleMemberResponse;
import me.yavor.issuetracker.data.dtos.workspace.RoleRequest;
import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;
import me.yavor.issuetracker.data.services.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** The workspace roles and who holds them. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/roles")
@RequiredArgsConstructor
public class WorkspaceRoleController {
    private final WorkspaceRoleService workspaceRoleService;
    private final WorkspaceRoleMemberService workspaceRoleMemberService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoleDetailResponse create(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                     @Valid @RequestBody RoleRequest body, HttpServletRequest request) {
        return workspaceRoleService.create(AuthenticatedUser.idOf(token), workspaceId, body.name(), body.description(),
                body.permissionKeys(), request.getRemoteAddr());
    }

    @PutMapping("/{roleId}")
    public RoleDetailResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                     @PathVariable UUID roleId, @Valid @RequestBody RoleRequest body,
                                     HttpServletRequest request) {
        return workspaceRoleService.update(AuthenticatedUser.idOf(token), workspaceId, roleId, body.name(),
                body.description(), body.permissionKeys(), request.getRemoteAddr());
    }

    @DeleteMapping("/{roleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId, @PathVariable UUID roleId,
                       HttpServletRequest request) {
        workspaceRoleService.delete(AuthenticatedUser.idOf(token), workspaceId, roleId, request.getRemoteAddr());
    }

    @GetMapping("/{roleId}/members")
    public List<RoleMemberResponse> members(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                            @PathVariable UUID roleId) {
        return workspaceRoleMemberService.list(AuthenticatedUser.idOf(token), workspaceId, roleId);
    }

    @GetMapping("/{roleId}/member-candidates")
    public List<UserSummaryResponse> candidates(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                                @PathVariable UUID roleId,
                                                @RequestParam(defaultValue = "") String search) {
        return workspaceRoleMemberService.candidates(AuthenticatedUser.idOf(token), workspaceId, roleId, search);
    }

    @DeleteMapping("/{roleId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId, @PathVariable UUID roleId,
                      @PathVariable UUID userId, HttpServletRequest request) {
        workspaceRoleMemberService.reset(AuthenticatedUser.idOf(token), workspaceId, roleId, userId,
                request.getRemoteAddr());
    }
}
