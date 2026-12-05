package me.yavor.issuetracker.data.entities.section;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

/** Primary key of {@link SectionKeyHistory}. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class SectionKeyHistoryId implements Serializable {
    private UUID workspaceId;
    private String oldKey;
}
