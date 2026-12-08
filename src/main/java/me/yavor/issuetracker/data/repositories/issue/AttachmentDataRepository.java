package me.yavor.issuetracker.data.repositories.issue;

import me.yavor.issuetracker.data.entities.issue.AttachmentData;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AttachmentDataRepository extends JpaRepository<AttachmentData, UUID> {
    Optional<AttachmentData> findByAttachmentIdAndWorkspaceId(UUID attachmentId, UUID workspaceId);
}
