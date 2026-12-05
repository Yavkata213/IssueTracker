package me.yavor.issuetracker.data.repositories.section;

import me.yavor.issuetracker.data.entities.section.Status;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StatusRepository extends JpaRepository<Status, UUID> {
    List<Status> findBySectionIdAndWorkspaceIdOrderByPositionAscIdAsc(UUID sectionId, UUID workspaceId);

    Optional<Status> findByIdAndSectionIdAndWorkspaceId(UUID id, UUID sectionId, UUID workspaceId);

    /** The issues in each status of the section; statuses without issues are missing. */
    @Query(value = """
            select i.status_id as id, count(*) as issues
            from issues i
            where i.section_id = :sectionId
            group by i.status_id
            """, nativeQuery = true)
    List<IssueCount> countIssues(@Param("sectionId") UUID sectionId);
}
