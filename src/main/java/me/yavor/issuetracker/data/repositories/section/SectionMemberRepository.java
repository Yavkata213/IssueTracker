package me.yavor.issuetracker.data.repositories.section;

import me.yavor.issuetracker.data.entities.section.SectionMember;
import me.yavor.issuetracker.data.entities.section.SectionMemberId;
import me.yavor.issuetracker.data.enums.MemberStatus;
import me.yavor.issuetracker.data.repositories.workspace.RoleMemberCount;
import me.yavor.issuetracker.data.repositories.workspace.RoleMemberRow;
import me.yavor.issuetracker.data.repositories.workspace.UserRow;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SectionMemberRepository extends JpaRepository<SectionMember, SectionMemberId> {
    /** The sections the person belongs to, inside one workspace. */
    List<SectionMember> findByWorkspaceIdAndUserId(UUID workspaceId, UUID userId);

    boolean existsBySectionIdAndRoleId(UUID sectionId, UUID roleId);

    /** The ids of everyone with a role in the section. */
    @Query("select m.userId from SectionMember m where m.sectionId = :sectionId")
    List<UUID> findUserIdsBySectionId(@Param("sectionId") UUID sectionId);

    /** The section roles of the given people in the workspace, by section name. */
    @Query("""
            select m.userId as userId, s.id as sectionId, s.name as sectionName, r.name as roleName
            from SectionMember m, Section s, Role r
            where m.workspaceId = :workspaceId and m.userId in :userIds and s.id = m.sectionId and r.id = m.roleId
            order by lower(s.name), s.id
            """)
    List<MemberSectionRoleRow> findRolesOfUsers(@Param("workspaceId") UUID workspaceId,
                                                @Param("userIds") Collection<UUID> userIds);

    @Query("""
            select m.roleId as roleId, count(m) as members
            from SectionMember m
            where m.sectionId = :sectionId
            group by m.roleId
            """)
    List<RoleMemberCount> countByRole(@Param("sectionId") UUID sectionId);

    @Query("""
            select u.id as userId, u.email as email, u.displayName as displayName, u.avatarUrl as avatarUrl,
                   m.addedAt as joinedAt
            from SectionMember m, User u
            where m.sectionId = :sectionId and m.roleId = :roleId and u.id = m.userId
            order by m.addedAt, u.id
            """)
    List<RoleMemberRow> findHolders(@Param("sectionId") UUID sectionId, @Param("roleId") UUID roleId);

    /** Active workspace members who are not in the section yet. Name or email contain {@code pattern}. */
    @Query("""
            select u.id as userId, u.email as email, u.displayName as displayName, u.avatarUrl as avatarUrl
            from WorkspaceMember w, User u
            where w.workspaceId = :workspaceId and u.id = w.userId and w.status = :status
              and not exists (select 1 from SectionMember s where s.sectionId = :sectionId and s.userId = u.id)
              and (lower(u.displayName) like :pattern escape '!' or lower(u.email) like :pattern escape '!')
            order by lower(u.displayName), u.id
            """)
    List<UserRow> findCandidates(@Param("workspaceId") UUID workspaceId, @Param("sectionId") UUID sectionId,
                                 @Param("status") MemberStatus status, @Param("pattern") String pattern,
                                 Pageable pageable);

    /** How many members of the section hold a role that grants the permission. */
    @Query("""
            select count(m)
            from SectionMember m, RolePermission rp, Permission p
            where m.sectionId = :sectionId and rp.roleId = m.roleId and p.id = rp.permissionId
              and p.permissionKey = :permissionKey
            """)
    long countHolders(@Param("sectionId") UUID sectionId, @Param("permissionKey") String permissionKey);
}
