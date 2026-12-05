package me.yavor.issuetracker.data.services.section;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.section.StatusOrderRequest;
import me.yavor.issuetracker.data.dtos.section.StatusRequest;
import me.yavor.issuetracker.data.dtos.section.StatusResponse;
import me.yavor.issuetracker.data.services.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** The statuses of one section. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/sections/{sectionId}/statuses")
@RequiredArgsConstructor
public class SectionStatusController {
    private final SectionStatusService sectionStatusService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StatusResponse create(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                 @PathVariable UUID sectionId, @Valid @RequestBody StatusRequest body) {
        return sectionStatusService.create(AuthenticatedUser.idOf(token), workspaceId, sectionId, body.name(),
                body.color());
    }

    /** Declared before the id path so that "order" is never read as an id. */
    @PutMapping("/order")
    public List<StatusResponse> reorder(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                        @PathVariable UUID sectionId, @Valid @RequestBody StatusOrderRequest body) {
        return sectionStatusService.reorder(AuthenticatedUser.idOf(token), workspaceId, sectionId,
                body.orderedStatusIds());
    }

    @PutMapping("/{statusId}")
    public StatusResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                 @PathVariable UUID sectionId, @PathVariable UUID statusId,
                                 @Valid @RequestBody StatusRequest body) {
        return sectionStatusService.update(AuthenticatedUser.idOf(token), workspaceId, sectionId, statusId,
                body.name(), body.color());
    }

    @DeleteMapping("/{statusId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                       @PathVariable UUID sectionId, @PathVariable UUID statusId) {
        sectionStatusService.delete(AuthenticatedUser.idOf(token), workspaceId, sectionId, statusId);
    }
}
