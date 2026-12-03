package me.yavor.issuetracker.data.entities.workspace;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import me.yavor.issuetracker.data.enums.RoleScope;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

/** One entry of the permission catalog (table permissions). Seed data: the application only reads it. */
@Entity
@Table(name = "permissions")
@Getter
@NoArgsConstructor
public class Permission {
    @Id
    private UUID id;

    /** For example {@code issue.edit}; see {@code PermissionKey}. */
    @Column(name = "key", nullable = false, updatable = false)
    private String permissionKey;

    @Column(nullable = false, updatable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false, updatable = false, columnDefinition = "role_scope")
    private RoleScope scope;

    /** The heading the role editor groups the permission under. */
    @Column(nullable = false, updatable = false)
    private String category;

    @Column(name = "sort_order", nullable = false, updatable = false)
    private int sortOrder;

    @Column(updatable = false)
    private String description;
}
