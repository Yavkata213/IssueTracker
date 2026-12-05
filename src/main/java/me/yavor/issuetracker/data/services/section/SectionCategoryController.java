package me.yavor.issuetracker.data.services.section;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.section.CategoryRequest;
import me.yavor.issuetracker.data.dtos.section.CategoryResponse;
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

import java.util.UUID;

/** The categories of one section. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/sections/{sectionId}/categories")
@RequiredArgsConstructor
public class SectionCategoryController {
    private final SectionCategoryService sectionCategoryService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse create(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                   @PathVariable UUID sectionId, @Valid @RequestBody CategoryRequest body) {
        return sectionCategoryService.create(AuthenticatedUser.idOf(token), workspaceId, sectionId, body.name(),
                body.description(), body.color(), body.showOnCards(), body.isArchived());
    }

    @PutMapping("/{categoryId}")
    public CategoryResponse update(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                   @PathVariable UUID sectionId, @PathVariable UUID categoryId,
                                   @Valid @RequestBody CategoryRequest body) {
        return sectionCategoryService.update(AuthenticatedUser.idOf(token), workspaceId, sectionId, categoryId,
                body.name(), body.description(), body.color(), body.showOnCards(), body.isArchived());
    }

    @DeleteMapping("/{categoryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                       @PathVariable UUID sectionId, @PathVariable UUID categoryId) {
        sectionCategoryService.delete(AuthenticatedUser.idOf(token), workspaceId, sectionId, categoryId);
    }
}
