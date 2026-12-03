package me.yavor.issuetracker.data.dtos.workspace;

import java.util.UUID;

/** A section role a member has, shown as a chip (type MemberSectionRole). Filled when sections are built. */
public record MemberSectionRoleResponse(UUID sectionId, String sectionName, String roleName) {
}
