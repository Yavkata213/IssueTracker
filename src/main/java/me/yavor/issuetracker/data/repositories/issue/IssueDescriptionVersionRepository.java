package me.yavor.issuetracker.data.repositories.issue;

import me.yavor.issuetracker.data.entities.issue.IssueDescriptionVersion;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IssueDescriptionVersionRepository extends JpaRepository<IssueDescriptionVersion, UUID> {
    Optional<IssueDescriptionVersion> findByIdAndIssueIdAndWorkspaceId(UUID id, UUID issueId, UUID workspaceId);

    Optional<IssueDescriptionVersion> findFirstByIssueIdAndWorkspaceIdOrderByCreatedAtDescIdDesc(UUID issueId,
                                                                                                 UUID workspaceId);

    /** A page of the history, newest first, starting before {@code before} (null: from the newest). */
    @Query("""
            select v from IssueDescriptionVersion v
            where v.issueId = :issueId and v.workspaceId = :workspaceId
              and (cast(:before as timestamp) is null or v.createdAt < :before)
            order by v.createdAt desc, v.id desc
            """)
    List<IssueDescriptionVersion> findPage(@Param("issueId") UUID issueId, @Param("workspaceId") UUID workspaceId,
                                           @Param("before") LocalDateTime before, Pageable page);

    /** The ids of the pictures that kept versions of the issue show. */
    @Query(value = """
            select distinct unnest(attachment_ids) from issue_description_versions
            where issue_id = :issueId and workspace_id = :workspaceId
            """, nativeQuery = true)
    List<UUID> pictureIdsOf(@Param("issueId") UUID issueId, @Param("workspaceId") UUID workspaceId);

    @Modifying
    @Query("delete from IssueDescriptionVersion v where v.createdAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff);
}
