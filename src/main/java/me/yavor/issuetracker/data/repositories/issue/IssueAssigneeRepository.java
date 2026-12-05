package me.yavor.issuetracker.data.repositories.issue;

import me.yavor.issuetracker.data.entities.issue.IssueAssignee;
import me.yavor.issuetracker.data.entities.issue.IssueAssigneeId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface IssueAssigneeRepository extends JpaRepository<IssueAssignee, IssueAssigneeId> {
    List<IssueAssignee> findByIssueId(UUID issueId);

    @Query("""
            select a from IssueAssignee a
            where a.issueId in (select i.id from Issue i where i.sectionId = :sectionId)
            """)
    List<IssueAssignee> findBySectionId(@Param("sectionId") UUID sectionId);
}
