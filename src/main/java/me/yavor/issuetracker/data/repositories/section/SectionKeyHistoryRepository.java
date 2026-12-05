package me.yavor.issuetracker.data.repositories.section;

import me.yavor.issuetracker.data.entities.section.SectionKeyHistory;
import me.yavor.issuetracker.data.entities.section.SectionKeyHistoryId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SectionKeyHistoryRepository extends JpaRepository<SectionKeyHistory, SectionKeyHistoryId> {
    Optional<SectionKeyHistory> findByWorkspaceIdAndOldKey(UUID workspaceId, String oldKey);

    void deleteByWorkspaceIdAndOldKey(UUID workspaceId, String oldKey);
}
