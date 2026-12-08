package me.yavor.issuetracker.data.entities.issue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/** A comment on an issue, or a reply to one (table issue_comments). Plain text, never markup. */
@Entity
@Table(name = "issue_comments")
@Getter
@Setter
@NoArgsConstructor
public class IssueComment {
    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "issue_id", nullable = false, updatable = false)
    private UUID issueId;

    /** Null when the account is gone. */
    @Column(name = "author_id", updatable = false)
    private UUID authorId;

    /** The top-level comment this one answers; null for a top-level comment. */
    @Column(name = "parent_comment_id", updatable = false)
    private UUID parentCommentId;

    /** Empty once the comment is deleted. */
    @Column(nullable = false)
    private String body;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "edited_at")
    private LocalDateTime editedAt;

    /** Set instead of removing the row when replies still need it. */
    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = DateUtils.now();
        }
    }
}
