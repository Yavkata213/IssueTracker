package me.yavor.issuetracker.data.entities.issue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.yavor.issuetracker.data.enums.IssuePriority;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/** An issue of a section (table issues). */
@Entity
@Table(name = "issues")
@Getter
@Setter
@NoArgsConstructor
public class Issue {
    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "section_id", nullable = false, updatable = false)
    private UUID sectionId;

    /** Shown as {@code <section key>-<number>}. */
    @Column(nullable = false, updatable = false)
    private int number;

    @Column(nullable = false)
    private String title;

    /** The editor document as JSON text (never HTML), or null. */
    @Column(columnDefinition = "jsonb")
    @ColumnTransformer(write = "cast(? as jsonb)")
    private String description;

    @Column(name = "status_id", nullable = false)
    private UUID statusId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false, columnDefinition = "issue_priority")
    private IssuePriority priority = IssuePriority.NONE;

    @Column(name = "effort_hours")
    private BigDecimal effortHours;

    @Column(name = "due_date")
    private LocalDate dueDate;

    /** Order inside the status column; a moved card gets the midpoint between its new neighbours. */
    @Column(name = "board_position", nullable = false)
    private BigDecimal boardPosition;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** The done flag, independent of the status. */
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "completed_by")
    private UUID completedBy;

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
