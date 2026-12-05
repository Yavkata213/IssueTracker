package me.yavor.issuetracker.data.dtos.issue;

import me.yavor.issuetracker.data.dtos.section.CategoryResponse;
import me.yavor.issuetracker.data.dtos.section.SectionResponse;
import me.yavor.issuetracker.data.dtos.section.StatusResponse;
import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;

import java.util.List;
import java.util.UUID;

/**
 * Everything the issue page and panel show (type IssueDetailData). Attachments, comments and activity are
 * not built yet and are always empty.
 */
public record IssueDetailResponse(IssueResponse issue, SectionResponse section, List<String> permissions,
                                  List<StatusResponse> statuses, List<CategoryResponse> categories,
                                  List<UUID> categoryIds, List<UserSummaryResponse> assignableUsers,
                                  List<UUID> assigneeIds, UserSummaryResponse createdBy, List<Object> attachments,
                                  List<Object> comments, List<Object> activity) {
}
