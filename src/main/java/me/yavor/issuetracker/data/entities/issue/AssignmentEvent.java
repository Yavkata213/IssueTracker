package me.yavor.issuetracker.data.entities.issue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.yavor.issuetracker.data.enums.AssignmentEventType;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

/** The append-only history behind the activity log of an issue (table assignment_events). */
@Entity
@Table(name = "assignment_events")
@Getter
@Setter
@NoArgsConstructor
public class AssignmentEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "issue_id", nullable = false, updatable = false)
    private UUID issueId;

    /** Who was assigned or unassigned. */
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    /** Who did it. */
    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false, updatable = false, columnDefinition = "assignment_event")
    private AssignmentEventType event;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = DateUtils.now();
        }
    }
}
