package me.yavor.issuetracker.data.entities.issue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.yavor.issuetracker.data.enums.DescriptionVersionSource;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** A saved copy of the description of an issue (table issue_description_versions). Never changed once written. */
@Entity
@Table(name = "issue_description_versions")
@Getter
@Setter
@NoArgsConstructor
public class IssueDescriptionVersion {
    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "issue_id", nullable = false, updatable = false)
    private UUID issueId;

    /** The editor document as JSON text. */
    @Column(nullable = false, updatable = false, columnDefinition = "jsonb")
    @ColumnTransformer(write = "cast(? as jsonb)")
    private String content;

    /** The pictures the copy shows; they are not deleted while the version exists. */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "attachment_ids", nullable = false, updatable = false, columnDefinition = "uuid[]")
    private List<UUID> attachmentIds = List.of();

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false, updatable = false, columnDefinition = "description_version_source")
    private DescriptionVersionSource source;

    /** Who caused the save; null when that account is gone. */
    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = DateUtils.now();
        }
    }
}
