package me.yavor.issuetracker.data.repositories.section;

import me.yavor.issuetracker.data.entities.section.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {
    List<Category> findBySectionIdAndWorkspaceIdOrderByNameAscIdAsc(UUID sectionId, UUID workspaceId);

    Optional<Category> findByIdAndSectionIdAndWorkspaceId(UUID id, UUID sectionId, UUID workspaceId);

    /** The issues that carry each category of the section; categories without issues are missing. */
    @Query(value = """
            select ic.category_id as id, count(*) as issues
            from issue_categories ic
            join categories c on c.id = ic.category_id
            where c.section_id = :sectionId
            group by ic.category_id
            """, nativeQuery = true)
    List<IssueCount> countIssues(@Param("sectionId") UUID sectionId);
}
