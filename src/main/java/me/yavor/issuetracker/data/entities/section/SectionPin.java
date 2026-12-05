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

/** A section a user pinned to the top of their sidebar (table section_pins). */
@Entity
@Table(name = "section_pins")
@IdClass(SectionMemberId.class)
@Getter
@Setter
@NoArgsConstructor
public class SectionPin {
    @Id
    @Column(name = "section_id", nullable = false, updatable = false)
    private UUID sectionId;

    @Id
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "pinned_at", nullable = false, updatable = false)
    private LocalDateTime pinnedAt;

    @PrePersist
    void onCreate() {
        if (pinnedAt == null) {
            pinnedAt = DateUtils.now();
        }
    }
}
