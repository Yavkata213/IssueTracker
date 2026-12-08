package me.yavor.issuetracker.data.entities.issue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.yavor.issuetracker.utils.general.DateUtils;

import java.time.LocalDateTime;
import java.util.UUID;

/** One update of the live document of a description (table issue_doc_updates). The bytes are opaque to Java. */
@Entity
@Table(name = "issue_doc_updates")
@Getter
@Setter
@NoArgsConstructor
public class IssueDocUpdate {
    /** Grows with every update: the order in which clients must hear about them. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long seq;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "issue_id", nullable = false, updatable = false)
    private UUID issueId;

    @Column(nullable = false, updatable = false)
    private byte[] content;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = DateUtils.now();
    }
}
