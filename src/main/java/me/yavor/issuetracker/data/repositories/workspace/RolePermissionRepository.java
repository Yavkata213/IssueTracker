package me.yavor.issuetracker.data.repositories.workspace;

import me.yavor.issuetracker.data.entities.workspace.RolePermission;
import me.yavor.issuetracker.data.entities.workspace.RolePermissionId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface RolePermissionRepository extends JpaRepository<RolePermission, RolePermissionId> {
    @Query("""
            select rp.roleId as roleId, p.permissionKey as permissionKey
            from RolePermission rp, Permission p
            where p.id = rp.permissionId and rp.roleId in :roleIds
            """)
    List<RolePermissionKey> findKeysByRoleIds(@Param("roleIds") Collection<UUID> roleIds);

    @Modifying
    @Query("delete from RolePermission rp where rp.roleId = :roleId and rp.permissionId in :permissionIds")
    void deleteByRoleIdAndPermissionIds(@Param("roleId") UUID roleId, @Param("permissionIds") Collection<UUID> permissionIds);
}
