package me.yavor.issuetracker.data.repositories.workspace;

import me.yavor.issuetracker.data.entities.workspace.Workspace;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface WorkspaceRepository extends JpaRepository<Workspace, UUID> {
    /** The slug must already be trimmed (it is lower case by its format). */
    boolean existsBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, UUID id);

    long countByOwnerId(UUID ownerId);
}
