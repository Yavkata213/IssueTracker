package me.yavor.issuetracker.data.repositories.issue;

import me.yavor.issuetracker.data.entities.issue.Issue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IssueRepository extends JpaRepository<Issue, UUID> {
    List<Issue> findBySectionIdAndWorkspaceIdOrderByBoardPositionAscIdAsc(UUID sectionId, UUID workspaceId);

    Optional<Issue> findByIdAndSectionIdAndWorkspaceId(UUID id, UUID sectionId, UUID workspaceId);

    Optional<Issue> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    Optional<Issue> findBySectionIdAndWorkspaceIdAndNumber(UUID sectionId, UUID workspaceId, int number);

    /** The largest position in a status column, or 0 when the column is empty. */
    @Query("select coalesce(max(i.boardPosition), 0) from Issue i where i.statusId = :statusId")
    BigDecimal lastPositionIn(@Param("statusId") UUID statusId);

    /** Hands out the next issue number of the section. One atomic statement: two requests never get the same number. */
    @Query(value = "update sections set issue_counter = issue_counter + 1 where id = :sectionId returning issue_counter",
            nativeQuery = true)
    int nextNumber(@Param("sectionId") UUID sectionId);
}
