package me.yavor.issuetracker.data.services.issue;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.issue.IssueListItemResponse;
import me.yavor.issuetracker.data.dtos.issue.IssueResponse;
import me.yavor.issuetracker.data.dtos.workspace.UserSummaryResponse;
import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.entities.issue.Issue;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Turns issues into what the API sends, and ids of people into their public part. */
@Component
@RequiredArgsConstructor
class IssueMapper {
    private final JsonMapper jsonMapper;
    private final UserRepository userRepository;

    IssueResponse toResponse(Issue issue) {
        return new IssueResponse(issue.getId(), issue.getWorkspaceId(), issue.getSectionId(), issue.getNumber(),
                issue.getTitle(), readDescription(issue.getDescription()), issue.getStatusId(), issue.getPriority(),
                issue.getEffortHours() == null
                        ? null
                        : issue.getEffortHours().doubleValue(),
                issue.getDueDate(), issue.getBoardPosition().doubleValue(), issue.getCreatedBy(),
                DateUtils.toInstant(issue.getCreatedAt()), DateUtils.toInstant(issue.getUpdatedAt()),
                DateUtils.toInstant(issue.getCompletedAt()), issue.getCompletedBy());
    }

    IssueListItemResponse toListItem(Issue issue, List<UUID> categoryIds, List<UUID> assigneeIds) {
        return new IssueListItemResponse(toResponse(issue), categoryIds, assigneeIds);
    }

    /** The public part of each person, by id; ids of unknown accounts are missing. */
    Map<UUID, UserSummaryResponse> usersById(Collection<UUID> userIds) {
        return userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, IssueMapper::toSummary));
    }

    private static UserSummaryResponse toSummary(User user) {
        return new UserSummaryResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getAvatarUrl());
    }

    private JsonNode readDescription(String description) {
        return description == null
                ? null
                : jsonMapper.readTree(description);
    }
}
