package me.yavor.issuetracker.data.entities.section;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.yavor.issuetracker.utils.general.DateUtils;

import java.time.LocalDateTime;
import java.util.UUID;

/** A key a section had before, so that old issue ids and links keep working (table section_key_history). */
@Entity
@Table(name = "section_key_history")
@IdClass(SectionKeyHistoryId.class)
@Getter
@Setter
@NoArgsConstructor
public class SectionKeyHistory {
    @Id
    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Id
    @Column(name = "old_key", nullable = false, updatable = false)
    private String oldKey;

    @Column(name = "section_id", nullable = false)
    private UUID sectionId;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private LocalDateTime changedAt;

    @PrePersist
    void onCreate() {
        if (changedAt == null) {
            changedAt = DateUtils.now();
        }
    }
}
