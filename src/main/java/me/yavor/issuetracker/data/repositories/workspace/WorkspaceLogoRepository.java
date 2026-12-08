package me.yavor.issuetracker.data.repositories.workspace;

import me.yavor.issuetracker.data.entities.workspace.WorkspaceLogo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** The key of a logo is its workspace, so the id of the workspace is the only lookup there is. */
public interface WorkspaceLogoRepository extends JpaRepository<WorkspaceLogo, UUID> {
}
