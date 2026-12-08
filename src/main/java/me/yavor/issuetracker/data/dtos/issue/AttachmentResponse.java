package me.yavor.issuetracker.data.dtos.issue;

import me.yavor.issuetracker.data.entities.issue.Attachment;
import me.yavor.issuetracker.utils.general.DateUtils;

import java.time.Instant;
import java.util.UUID;

/**
 * A file of an issue (type Attachment). {@code downloadUrl} is the API path of its bytes; the request needs the
 * access token like every other one, so the frontend fetches it instead of putting it in a link.
 */
public record AttachmentResponse(UUID id, UUID workspaceId, UUID issueId, UUID uploadedBy, String fileName,
                                 String contentType, long sizeBytes, boolean isInline, Instant createdAt,
                                 String downloadUrl) {
    public static AttachmentResponse of(Attachment attachment, UUID sectionId) {
        String downloadUrl = "/api/workspaces/%s/sections/%s/issues/%s/attachments/%s/content".formatted(
                attachment.getWorkspaceId(), sectionId, attachment.getIssueId(), attachment.getId());

        return new AttachmentResponse(attachment.getId(), attachment.getWorkspaceId(), attachment.getIssueId(),
                attachment.getUploadedBy(), attachment.getFileName(), attachment.getContentType(),
                attachment.getSizeBytes(), attachment.isInline(), DateUtils.toInstant(attachment.getCreatedAt()),
                downloadUrl);
    }
}
