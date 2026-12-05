package me.yavor.issuetracker.data.entities.issue;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

/** Primary key of {@link IssueCategory}. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class IssueCategoryId implements Serializable {
    private UUID issueId;
    private UUID categoryId;
}
