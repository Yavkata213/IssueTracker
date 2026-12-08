package me.yavor.issuetracker.data.services.attachment;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.AttachmentResponse;
import me.yavor.issuetracker.data.services.security.AuthenticatedUser;
import me.yavor.issuetracker.web.FileResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

/** Files and pictures of an issue. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/sections/{sectionId}/issues/{issueId}/attachments")
@RequiredArgsConstructor
public class AttachmentController {
    /** A file never changes under its id, so the browser may keep it; it is private to the signed-in user. */
    private static final CacheControl CACHE = CacheControl.maxAge(Duration.ofDays(1)).cachePrivate();

    private final AttachmentService attachmentService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public AttachmentResponse upload(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                     @PathVariable UUID sectionId, @PathVariable UUID issueId,
                                     @RequestParam("file") MultipartFile file,
                                     @RequestParam(name = "inline", defaultValue = "false") boolean inline) {
        return attachmentService.upload(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, file, inline);
    }

    @DeleteMapping("/{attachmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                       @PathVariable UUID sectionId, @PathVariable UUID issueId, @PathVariable UUID attachmentId) {
        attachmentService.delete(AuthenticatedUser.idOf(token), workspaceId, sectionId, issueId, attachmentId);
    }

    /** Pictures are shown in the page, every other file is a download. */
    @GetMapping("/{attachmentId}/content")
    public ResponseEntity<byte[]> content(@AuthenticationPrincipal Jwt token, @PathVariable UUID workspaceId,
                                          @PathVariable UUID sectionId, @PathVariable UUID issueId,
                                          @PathVariable UUID attachmentId) {
        AttachmentContent content = attachmentService.content(AuthenticatedUser.idOf(token), workspaceId, sectionId,
                issueId, attachmentId);

        ContentDisposition.Builder disposition = content.picture()
                ? ContentDisposition.inline()
                : ContentDisposition.attachment();

        return FileResponse.of(content.contentType(), content.bytes(),
                disposition.filename(content.fileName(), StandardCharsets.UTF_8).build(), CACHE);
    }
}
