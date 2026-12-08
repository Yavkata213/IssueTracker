package me.yavor.issuetracker.data.dtos.issue;

import me.yavor.issuetracker.data.dtos.section.CategoryResponse;
import me.yavor.issuetracker.data.dtos.section.SectionResponse;
import me.yavor.issuetracker.data.dtos.section.StatusResponse;
import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;

import java.util.List;
import java.util.UUID;

/**
 * Everything the issue page and panel show (type IssueDetailData). Activity is not built yet and is always empty.
 */
public record IssueDetailResponse(IssueResponse issue, SectionResponse section, List<String> permissions,
                                  List<StatusResponse> statuses, List<CategoryResponse> categories,
                                  List<UUID> categoryIds, List<UserSummaryResponse> assignableUsers,
                                  List<UUID> assigneeIds, UserSummaryResponse createdBy,
                                  List<AttachmentResponse> attachments, List<CommentResponse> comments,
                                  List<Object> activity) {
}
