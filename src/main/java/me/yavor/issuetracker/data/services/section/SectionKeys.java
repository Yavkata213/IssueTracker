package me.yavor.issuetracker.data.services.section;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.section.Section;
import me.yavor.issuetracker.data.entities.section.SectionKeyHistory;
import me.yavor.issuetracker.data.repositories.section.SectionKeyHistoryRepository;
import me.yavor.issuetracker.data.repositories.section.SectionRepository;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * The keys of the sections of a workspace. A key is unique in the workspace, and an old key stays reserved
 * for its section, so that old issue ids keep working. Runs inside the caller's transaction.
 */
@Component
@RequiredArgsConstructor
class SectionKeys {
    private final SectionRepository sectionRepository;
    private final SectionKeyHistoryRepository sectionKeyHistoryRepository;

    /**
     * Throws unless the key is free in the workspace. Two requests that pick the same key at once are
     * separated by the unique indexes (HTTP 409).
     *
     * @param ownSectionId the section that wants the key, or null for a section that does not exist yet
     */
    void requireFree(UUID workspaceId, String key, UUID ownSectionId) {
        boolean usedNow = sectionRepository.findByWorkspaceIdAndSectionKey(workspaceId, key)
                .filter(other -> !other.getId().equals(ownSectionId))
                .isPresent();

        boolean usedBefore = sectionKeyHistoryRepository.findByWorkspaceIdAndOldKey(workspaceId, key)
                .filter(history -> !history.getSectionId().equals(ownSectionId))
                .isPresent();

        if (usedNow || usedBefore) {
            throw new InvalidInputException("This key is already used in the workspace.", "key");
        }
    }

    /** Remembers the key the section had, and forgets the new key if the section had it before. */
    void recordChange(Section section, String newKey) {
        SectionKeyHistory old = new SectionKeyHistory();
        old.setWorkspaceId(section.getWorkspaceId());
        old.setOldKey(section.getSectionKey());
        old.setSectionId(section.getId());

        sectionKeyHistoryRepository.deleteByWorkspaceIdAndOldKey(section.getWorkspaceId(), newKey);
        sectionKeyHistoryRepository.flush();
        sectionKeyHistoryRepository.save(old);
    }
}
