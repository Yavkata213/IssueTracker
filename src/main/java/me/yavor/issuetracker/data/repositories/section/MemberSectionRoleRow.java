package me.yavor.issuetracker.data.repositories.section;

import java.util.UUID;

/** A section role of a person, with the names the members table shows. */
public interface MemberSectionRoleRow {
    UUID getUserId();

    UUID getSectionId();

    String getSectionName();

    String getRoleName();
}
