package me.yavor.issuetracker.data.entities.issue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/** A category an issue carries (table issue_categories). */
@Entity
@Table(name = "issue_categories")
@IdClass(IssueCategoryId.class)
@Getter
@Setter
@NoArgsConstructor
public class IssueCategory {
    @Id
    @Column(name = "issue_id", nullable = false, updatable = false)
    private UUID issueId;

    @Id
    @Column(name = "category_id", nullable = false, updatable = false)
    private UUID categoryId;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;
}
