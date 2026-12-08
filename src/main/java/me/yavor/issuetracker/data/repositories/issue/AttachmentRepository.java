package me.yavor.issuetracker.data.repositories.issue;

import me.yavor.issuetracker.data.entities.issue.Attachment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttachmentRepository extends JpaRepository<Attachment, UUID> {
    List<Attachment> findByIssueIdAndWorkspaceIdOrderByCreatedAtAscIdAsc(UUID issueId, UUID workspaceId);

    Optional<Attachment> findByIdAndIssueIdAndWorkspaceId(UUID id, UUID issueId, UUID workspaceId);

    /** The pictures of the description (inline attachments) of an issue. */
    List<Attachment> findByIssueIdAndWorkspaceIdAndInlineTrue(UUID issueId, UUID workspaceId);
}
