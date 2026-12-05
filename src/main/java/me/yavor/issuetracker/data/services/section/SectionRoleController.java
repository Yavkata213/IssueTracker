package me.yavor.issuetracker.data.services.section;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.RoleDetailResponse;
import me.yavor.issuetracker.data.dtos.workspace.RoleMemberResponse;
import me.yavor.issuetracker.data.dtos.workspace.RoleRequest;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** The roles of one section and who holds them. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/sections/{sectionId}/roles")
@RequiredArgsConstructor
public class SectionRoleController {
    private final SectionRoleService sectionRoleService;
    private final SectionMemberService sectionMemberService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoleDetailResponse create(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                     @PathVariable UUID sectionId, @Valid @RequestBody RoleRequest body) {
        return sectionRoleService.create(AuthenticatedUser.idOf(token), workspaceId, sectionId, body.name(),
                body.description(), body.permissionKeys());
    }

    @PutMapping("/{roleId}")
    public RoleDetailResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                     @PathVariable UUID sectionId, @PathVariable UUID roleId,
                                     @Valid @RequestBody RoleRequest body) {
        return sectionRoleService.update(AuthenticatedUser.idOf(token), workspaceId, sectionId, roleId, body.name(),
                body.description(), body.permissionKeys());
    }

    @DeleteMapping("/{roleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                       @PathVariable UUID sectionId, @PathVariable UUID roleId) {
        sectionRoleService.delete(AuthenticatedUser.idOf(token), workspaceId, sectionId, roleId);
    }

    @GetMapping("/{roleId}/members")
    public List<RoleMemberResponse> members(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                            @PathVariable UUID sectionId, @PathVariable UUID roleId) {
        return sectionMemberService.list(AuthenticatedUser.idOf(token), workspaceId, sectionId, roleId);
    }
}
