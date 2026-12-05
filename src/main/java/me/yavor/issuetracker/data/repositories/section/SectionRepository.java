package me.yavor.issuetracker.data.repositories.section;

import me.yavor.issuetracker.data.entities.section.Section;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SectionRepository extends JpaRepository<Section, UUID> {
    Optional<Section> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    Optional<Section> findByWorkspaceIdAndSectionKey(UUID workspaceId, String sectionKey);

    /** Every section of the workspace; the caller keeps the ones the user may see. */
    List<Section> findByWorkspaceId(UUID workspaceId);
}
