package me.yavor.issuetracker.data.entities.issue;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

/** Primary key of {@link IssueAssignee}. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class IssueAssigneeId implements Serializable {
    private UUID issueId;
    private UUID userId;
}
