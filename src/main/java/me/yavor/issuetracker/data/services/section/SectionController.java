package me.yavor.issuetracker.data.services.section;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.section.SectionRequest;
import me.yavor.issuetracker.data.dtos.section.SectionResponse;
import me.yavor.issuetracker.data.dtos.section.SectionSettingsResponse;
import me.yavor.issuetracker.data.dtos.section.SidebarSectionResponse;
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

import java.util.List;
import java.util.UUID;

/** The sections of a workspace and the general settings of one section. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/sections")
@RequiredArgsConstructor
public class SectionController {
    private final SectionService sectionService;
    private final SectionSettingsService sectionSettingsService;

    @GetMapping
    public List<SidebarSectionResponse> list(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId) {
        return sectionService.list(AuthenticatedUser.idOf(token), workspaceId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SectionResponse create(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                  @Valid @RequestBody SectionRequest body, HttpServletRequest request) {
        return sectionService.create(AuthenticatedUser.idOf(token), workspaceId, body.name(), body.key(), body.icon(),
                body.description(), request.getRemoteAddr());
    }

    @GetMapping("/by-key/{sectionKey}/settings")
    public SectionSettingsResponse settings(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                            @PathVariable String sectionKey) {
        return sectionSettingsService.get(AuthenticatedUser.idOf(token), workspaceId, sectionKey);
    }

    @PatchMapping("/{sectionId}")
    public SectionResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                  @PathVariable UUID sectionId, @Valid @RequestBody SectionRequest body) {
        return sectionSettingsService.update(AuthenticatedUser.idOf(token), workspaceId, sectionId, body.name(),
                body.key(), body.icon(), body.description());
    }

    @PutMapping("/{sectionId}/pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void pin(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId, @PathVariable UUID sectionId) {
        sectionService.setPinned(AuthenticatedUser.idOf(token), workspaceId, sectionId, true);
    }

    @DeleteMapping("/{sectionId}/pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unpin(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                      @PathVariable UUID sectionId) {
        sectionService.setPinned(AuthenticatedUser.idOf(token), workspaceId, sectionId, false);
    }
}
