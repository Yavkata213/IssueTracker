package me.yavor.issuetracker.data.repositories.issue;

import me.yavor.issuetracker.data.entities.issue.IssueDocUpdate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface IssueDocUpdateRepository extends JpaRepository<IssueDocUpdate, Long> {
    List<IssueDocUpdate> findByIssueIdAndWorkspaceIdOrderBySeqAsc(UUID issueId, UUID workspaceId);

    /** Bytes stored for the issue. */
    @Query(value = "select coalesce(sum(length(content)), 0) from issue_doc_updates where issue_id = :issueId "
            + "and workspace_id = :workspaceId", nativeQuery = true)
    long totalBytes(UUID issueId, UUID workspaceId);

    /** The newest update number of the issue, 0 when there is none. */
    @Query(value = "select coalesce(max(seq), 0) from issue_doc_updates where issue_id = :issueId "
            + "and workspace_id = :workspaceId", nativeQuery = true)
    long newestSeq(UUID issueId, UUID workspaceId);

    @Modifying
    @Query("delete from IssueDocUpdate u where u.issueId = :issueId and u.workspaceId = :workspaceId "
            + "and u.seq <= :upTo")
    int deleteUpTo(UUID issueId, UUID workspaceId, long upTo);

    /** The whole live text of an issue (it is started again from the stored JSON). */
    @Modifying
    @Query("delete from IssueDocUpdate u where u.issueId = :issueId and u.workspaceId = :workspaceId")
    int deleteAllOf(UUID issueId, UUID workspaceId);
}
