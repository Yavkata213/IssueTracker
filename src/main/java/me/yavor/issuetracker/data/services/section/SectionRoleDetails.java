package me.yavor.issuetracker.data.services.section;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.RoleDetailResponse;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.repositories.section.SectionMemberRepository;
import me.yavor.issuetracker.data.repositories.workspace.RoleMemberCount;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.services.workspace.RoleDetails;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** The section roles with their members in the section and their permissions, as the settings page shows them. */
@Component
@RequiredArgsConstructor
class SectionRoleDetails {
    private final RoleRepository roleRepository;
    private final SectionMemberRepository sectionMemberRepository;
    private final RoleDetails roleDetails;

    /** Every role of the section, oldest first. */
    List<RoleDetailResponse> listFor(UUID workspaceId, UUID sectionId) {
        return roleDetails.of(roleRepository.findByWorkspaceIdAndSectionIdOrderById(workspaceId, sectionId),
                memberCounts(sectionId));
    }

    RoleDetailResponse of(Role role) {
        return roleDetails.of(List.of(role), memberCounts(role.getSectionId())).getFirst();
    }

    private Map<UUID, Long> memberCounts(UUID sectionId) {
        return sectionMemberRepository.countByRole(sectionId).stream()
                .collect(Collectors.toMap(RoleMemberCount::getRoleId, RoleMemberCount::getMembers));
    }
}
