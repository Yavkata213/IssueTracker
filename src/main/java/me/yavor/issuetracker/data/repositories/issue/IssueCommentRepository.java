package me.yavor.issuetracker.data.repositories.issue;

import me.yavor.issuetracker.data.entities.issue.IssueComment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IssueCommentRepository extends JpaRepository<IssueComment, UUID> {
    List<IssueComment> findByIssueIdAndWorkspaceIdOrderByCreatedAtAscIdAsc(UUID issueId, UUID workspaceId);

    Optional<IssueComment> findByIdAndIssueIdAndWorkspaceId(UUID id, UUID issueId, UUID workspaceId);

    long countByParentCommentIdAndWorkspaceId(UUID parentCommentId, UUID workspaceId);
}
