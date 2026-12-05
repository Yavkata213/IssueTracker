package me.yavor.issuetracker.data.entities.section;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

/** Primary key of {@link SectionMember}. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class SectionMemberId implements Serializable {
    private UUID sectionId;
    private UUID userId;
}
