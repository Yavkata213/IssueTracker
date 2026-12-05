package me.yavor.issuetracker.data.repositories.workspace;

import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.enums.RoleScope;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RoleRepository extends JpaRepository<Role, UUID> {
    /** Roles by id, but only inside the given workspaces. */
    List<Role> findByIdInAndWorkspaceIdIn(Collection<UUID> ids, Collection<UUID> workspaceIds);

    /** The WORKSPACE roles of a workspace, oldest first (ids are time ordered). */
    List<Role> findByWorkspaceIdAndScopeOrderById(UUID workspaceId, RoleScope scope);

    Optional<Role> findByIdAndWorkspaceIdAndScope(UUID id, UUID workspaceId, RoleScope scope);

    /** The roles of one section, oldest first. */
    List<Role> findByWorkspaceIdAndSectionIdOrderById(UUID workspaceId, UUID sectionId);

    Optional<Role> findByIdAndWorkspaceIdAndSectionId(UUID id, UUID workspaceId, UUID sectionId);
}
