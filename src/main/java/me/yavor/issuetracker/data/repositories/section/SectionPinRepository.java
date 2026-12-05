package me.yavor.issuetracker.data.repositories.section;

import me.yavor.issuetracker.data.entities.section.SectionMemberId;
import me.yavor.issuetracker.data.entities.section.SectionPin;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface SectionPinRepository extends JpaRepository<SectionPin, SectionMemberId> {
    List<SectionPin> findByWorkspaceIdAndUserId(UUID workspaceId, UUID userId);

    /** Pins the section; pinning it again changes nothing. One atomic statement, so two clicks at once are safe. */
    @Modifying
    @Query(value = """
            insert into section_pins (workspace_id, section_id, user_id)
            values (:workspaceId, :sectionId, :userId)
            on conflict do nothing
            """, nativeQuery = true)
    void pin(@Param("workspaceId") UUID workspaceId, @Param("sectionId") UUID sectionId, @Param("userId") UUID userId);

    @Modifying
    @Query("delete from SectionPin p where p.sectionId = :sectionId and p.userId = :userId")
    void unpin(@Param("sectionId") UUID sectionId, @Param("userId") UUID userId);
}
