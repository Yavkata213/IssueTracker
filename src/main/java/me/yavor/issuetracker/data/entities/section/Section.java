package me.yavor.issuetracker.data.entities.section;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.hibernate.annotations.UuidGenerator;

import java.time.LocalDateTime;
import java.util.UUID;

/** A section of a workspace: its settings, and the counter behind its issue numbers (table sections). */
@Entity
@Table(name = "sections")
@Getter
@Setter
@NoArgsConstructor
public class Section {
    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(nullable = false)
    private String name;

    /** 2 to 5 capital letters, unique in the workspace. Called {@code key} in the table; renamed here because it is a query keyword. */
    @Column(name = "key", nullable = false)
    private String sectionKey;

    @Column(nullable = false)
    private String icon;

    private String description;

    /** Last issue number handed out. Only changed by an atomic update, never through this entity. */
    @Column(name = "issue_counter", nullable = false, insertable = false, updatable = false)
    private int issueCounter;

    /** The SECTION role of whoever sees the section without a role of their own. */
    @Column(name = "default_role_id")
    private UUID defaultRoleId;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = DateUtils.now();
        }

        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = DateUtils.now();
    }
}
