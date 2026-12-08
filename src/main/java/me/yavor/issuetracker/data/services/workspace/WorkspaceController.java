package me.yavor.issuetracker.data.services.workspace;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.CreateWorkspaceRequest;
import me.yavor.issuetracker.data.dtos.workspace.UpdateWorkspaceRequest;
import me.yavor.issuetracker.data.dtos.workspace.WorkspaceResponse;
import me.yavor.issuetracker.data.dtos.workspace.WorkspaceSettingsResponse;
import me.yavor.issuetracker.data.dtos.workspace.WorkspaceSummaryResponse;
import me.yavor.issuetracker.data.services.security.AuthenticatedUser;
import me.yavor.issuetracker.web.FileResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** The workspaces of the signed-in user and the settings of one workspace. */
@RestController
@RequestMapping("/api/workspaces")
@RequiredArgsConstructor
public class WorkspaceController {
    /** The address of a logo carries its version, so a logo under one address never changes. */
    private static final CacheControl LOGO_CACHE = CacheControl.maxAge(Duration.ofDays(365)).cachePrivate();

    private final WorkspaceService workspaceService;
    private final WorkspaceSettingsService workspaceSettingsService;

    @GetMapping
    public List<WorkspaceSummaryResponse> list(@AuthenticationPrincipal Jwt token) {
        return workspaceService.listFor(AuthenticatedUser.idOf(token));
    }

    /** The signed-in user becomes the owner of the new workspace. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WorkspaceResponse create(@AuthenticationPrincipal Jwt token, @Valid @RequestBody CreateWorkspaceRequest body,
                                    HttpServletRequest request) {
        return workspaceService.create(AuthenticatedUser.idOf(token), body.name(), body.slug(), request.getRemoteAddr());
    }

    @GetMapping("/{workspaceId}/settings")
    public WorkspaceSettingsResponse settings(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId) {
        return workspaceSettingsService.get(AuthenticatedUser.idOf(token), workspaceId);
    }

    /** The General tab without a new logo (JSON). {@code removeLogo} drops the current one. */
    @PatchMapping(value = "/{workspaceId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public WorkspaceResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                    @Valid @RequestBody UpdateWorkspaceRequest body, HttpServletRequest request) {
        return workspaceSettingsService.update(AuthenticatedUser.idOf(token), workspaceId, body.name(), body.slug(),
                body.defaultRoleId(), body.removeLogo(), null, request.getRemoteAddr());
    }

    /** The General tab with a new logo: the JSON of the other form in the part "data" and the picture in "logo". */
    @PatchMapping(value = "/{workspaceId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public WorkspaceResponse updateWithLogo(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                            @Valid @RequestPart("data") UpdateWorkspaceRequest body,
                                            @RequestPart("logo") MultipartFile logo, HttpServletRequest request) {
        return workspaceSettingsService.update(AuthenticatedUser.idOf(token), workspaceId, body.name(), body.slug(),
                body.defaultRoleId(), body.removeLogo(), logo, request.getRemoteAddr());
    }

    @GetMapping("/{workspaceId}/logo")
    public ResponseEntity<byte[]> logo(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId) {
        LogoContent logo = workspaceSettingsService.logo(AuthenticatedUser.idOf(token), workspaceId);

        return FileResponse.of(logo.contentType(), logo.bytes(), null, LOGO_CACHE);
    }
}
