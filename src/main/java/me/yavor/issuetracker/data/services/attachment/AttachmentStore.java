package me.yavor.issuetracker.data.services.attachment;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.issue.AttachmentData;
import me.yavor.issuetracker.data.repositories.issue.AttachmentDataRepository;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Where the bytes of attachments are kept: the database today. The service only uses these two methods, so moving
 * the files elsewhere later changes this class only. Removing an attachment removes its bytes (ON DELETE CASCADE).
 */
@Component
@RequiredArgsConstructor
class AttachmentStore {
    private final AttachmentDataRepository attachmentDataRepository;

    void save(UUID workspaceId, UUID attachmentId, byte[] content) {
        AttachmentData data = new AttachmentData();
        data.setAttachmentId(attachmentId);
        data.setWorkspaceId(workspaceId);
        data.setContent(content);

        attachmentDataRepository.save(data);
    }

    byte[] load(UUID workspaceId, UUID attachmentId) {
        return attachmentDataRepository.findByAttachmentIdAndWorkspaceId(attachmentId, workspaceId)
                .map(AttachmentData::getContent)
                .orElseThrow(() -> new ResourceNotFoundException(AttachmentService.NOT_FOUND));
    }
}
