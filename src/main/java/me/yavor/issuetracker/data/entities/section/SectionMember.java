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

/** A user's membership of a section, with their SECTION role of that section (table section_members). */
@Entity
@Table(name = "section_members")
@IdClass(SectionMemberId.class)
@Getter
@Setter
@NoArgsConstructor
public class SectionMember {
    @Id
    @Column(name = "section_id", nullable = false, updatable = false)
    private UUID sectionId;

    @Id
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "role_id", nullable = false)
    private UUID roleId;

    @Column(name = "added_at", nullable = false, updatable = false)
    private LocalDateTime addedAt;

    @PrePersist
    void onCreate() {
        if (addedAt == null) {
            addedAt = DateUtils.now();
        }
    }
}
