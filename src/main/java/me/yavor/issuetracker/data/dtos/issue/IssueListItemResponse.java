package me.yavor.issuetracker.data.dtos.issue;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.util.List;
import java.util.UUID;

/** An issue as the board needs it, with its category and assignee ids (type IssueListItem). */
public record IssueListItemResponse(@JsonUnwrapped IssueResponse issue, List<UUID> categoryIds,
                                    List<UUID> assigneeIds) {
}
