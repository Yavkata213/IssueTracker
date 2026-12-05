package me.yavor.issuetracker.data.repositories.issue;

import me.yavor.issuetracker.data.entities.issue.IssueCategory;
import me.yavor.issuetracker.data.entities.issue.IssueCategoryId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface IssueCategoryRepository extends JpaRepository<IssueCategory, IssueCategoryId> {
    List<IssueCategory> findByIssueId(UUID issueId);

    @Query("""
            select c from IssueCategory c
            where c.issueId in (select i.id from Issue i where i.sectionId = :sectionId)
            """)
    List<IssueCategory> findBySectionId(@Param("sectionId") UUID sectionId);
}
