package me.yavor.issuetracker.data.repositories.workspace;

import me.yavor.issuetracker.data.entities.workspace.Permission;
import me.yavor.issuetracker.data.enums.RoleScope;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PermissionRepository extends JpaRepository<Permission, UUID> {
    List<Permission> findByScopeOrderBySortOrder(RoleScope scope);
}
