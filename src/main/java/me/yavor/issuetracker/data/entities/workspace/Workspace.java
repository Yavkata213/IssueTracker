package me.yavor.issuetracker.data.entities.workspace;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.hibernate.annotations.UuidGenerator;

import java.time.LocalDateTime;
import java.util.UUID;

/** A workspace: the tenant that owns sections, roles and members (table workspaces). */
@Entity
@Table(name = "workspaces")
@Getter
@Setter
@NoArgsConstructor
public class Workspace {
    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false)
    private String name;

    /** Part of the workspace URL. Lower case letters, digits and single hyphens. */
    @Column(nullable = false, unique = true)
    private String slug;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    /** When the logo was last set, or null without a logo. The logo itself is a WorkspaceLogo. */
    @Column(name = "logo_updated_at")
    private LocalDateTime logoUpdatedAt;

    /** The WORKSPACE role new members get. */
    @Column(name = "default_role_id")
    private UUID defaultRoleId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = DateUtils.now();
        }
    }
}
