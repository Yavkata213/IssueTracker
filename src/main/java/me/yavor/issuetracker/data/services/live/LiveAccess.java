package me.yavor.issuetracker.data.services.live;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.enums.LiveTopicType;
import me.yavor.issuetracker.data.repositories.issue.IssueRepository;
import me.yavor.issuetracker.data.services.issue.IssueService;
import me.yavor.issuetracker.data.services.section.SectionAccess;
import me.yavor.issuetracker.utils.exceptions.impl.business.BusinessException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Whether a user may follow a topic: the same rule as reading it through the API (seeing the section). */
@Service
@RequiredArgsConstructor
class LiveAccess {
    private final SectionAccess sectionAccess;
    private final IssueRepository issueRepository;

    /**
     * @throws ResourceNotFoundException when the section or issue is not there or not visible to the user (another
     *                                   workspace's rows look the same)
     */
    public void require(UUID userId, LiveSubscription subscription) {
        sectionAccess.requireVisible(userId, subscription.workspaceId(), subscription.sectionId());

        if (subscription.topic().type() == LiveTopicType.SECTION) {
            return;
        }

        UUID issueId = subscription.topic().id();

        if (issueRepository.findByIdAndSectionIdAndWorkspaceId(issueId, subscription.sectionId(),
                subscription.workspaceId()).isEmpty()) {
            throw new ResourceNotFoundException(IssueService.NOT_FOUND);
        }
    }

    /** True while the user may still follow the topic. */
    boolean isAllowed(UUID userId, LiveSubscription subscription) {
        try {
            require(userId, subscription);

            return true;
        } catch (BusinessException refused) {
            return false;
        }
    }
}
