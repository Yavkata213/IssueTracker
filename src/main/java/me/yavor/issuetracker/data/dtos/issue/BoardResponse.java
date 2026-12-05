package me.yavor.issuetracker.data.dtos.issue;

import me.yavor.issuetracker.data.dtos.section.CategoryResponse;
import me.yavor.issuetracker.data.dtos.section.SectionResponse;
import me.yavor.issuetracker.data.dtos.section.StatusResponse;
import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;

import java.util.List;

/**
 * Everything the board and the table of a section show (type SectionBoardData). {@code members} are the
 * people who are assigned to an issue, and the signed-in user.
 */
public record BoardResponse(SectionResponse section, String sectionRoleName, List<String> permissions,
                            List<StatusResponse> statuses, List<CategoryResponse> categories,
                            List<UserSummaryResponse> members, List<IssueListItemResponse> issues) {
}
