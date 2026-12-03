package me.yavor.issuetracker.data.entities.workspace;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** A permission a role grants (table role_permissions). */
@Entity
@Table(name = "role_permissions")
@IdClass(RolePermissionId.class)
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class RolePermission {
    @Id
    @Column(name = "role_id", nullable = false, updatable = false)
    private UUID roleId;

    @Id
    @Column(name = "permission_id", nullable = false, updatable = false)
    private UUID permissionId;
}
