package me.yavor.issuetracker.data.repositories.workspace;

import me.yavor.issuetracker.data.entities.workspace.WorkspaceMember;
import me.yavor.issuetracker.data.entities.workspace.WorkspaceMemberId;
import me.yavor.issuetracker.data.enums.MemberStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface WorkspaceMemberRepository extends JpaRepository<WorkspaceMember, WorkspaceMemberId> {
    List<WorkspaceMember> findByUserIdAndStatus(UUID userId, MemberStatus status);

    boolean existsByWorkspaceIdAndRoleId(UUID workspaceId, UUID roleId);

    @Query("""
            select m.workspaceId as workspaceId, count(m) as members
            from WorkspaceMember m
            where m.workspaceId in :workspaceIds
            group by m.workspaceId
            """)
    List<MemberCount> countByWorkspaceIds(@Param("workspaceIds") Collection<UUID> workspaceIds);

    @Query("""
            select m.roleId as roleId, count(m) as members
            from WorkspaceMember m
            where m.workspaceId = :workspaceId
            group by m.roleId
            """)
    List<RoleMemberCount> countByRole(@Param("workspaceId") UUID workspaceId);

    @Query("""
            select m.status as status, count(m) as members
            from WorkspaceMember m
            where m.workspaceId = :workspaceId
            group by m.status
            """)
    List<StatusCount> countByStatus(@Param("workspaceId") UUID workspaceId);

    @Query("""
            select u.id as userId, u.email as email, u.displayName as displayName, u.avatarUrl as avatarUrl,
                   m.joinedAt as joinedAt
            from WorkspaceMember m, User u
            where m.workspaceId = :workspaceId and m.roleId = :roleId and u.id = m.userId
            order by m.joinedAt, u.id
            """)
    List<RoleMemberRow> findHolders(@Param("workspaceId") UUID workspaceId, @Param("roleId") UUID roleId);

    /** Active members who do not hold the role and are not the given person (the owner). Name or email contain {@code pattern}. */
    @Query("""
            select u.id as userId, u.email as email, u.displayName as displayName, u.avatarUrl as avatarUrl
            from WorkspaceMember m, User u
            where m.workspaceId = :workspaceId and u.id = m.userId and m.status = :status
              and m.roleId <> :roleId and u.id <> :excludedUserId
              and (lower(u.displayName) like :pattern escape '!' or lower(u.email) like :pattern escape '!')
            order by lower(u.displayName), u.id
            """)
    List<UserRow> findCandidates(@Param("workspaceId") UUID workspaceId, @Param("roleId") UUID roleId,
                                 @Param("excludedUserId") UUID excludedUserId, @Param("status") MemberStatus status,
                                 @Param("pattern") String pattern,
                                 Pageable pageable);

    /**
     * One page of the members table. The caller sorts by the select aliases ({@code displayName}, {@code joinedAt}, ...).
     * With {@code inSection} only the members of the section {@code sectionId} are shown; otherwise that id is ignored.
     */
    @Query(value = """
            select u.id as userId, u.email as email, u.displayName as displayName, u.avatarUrl as avatarUrl,
                   m.roleId as roleId, r.name as roleName, m.status as status, m.joinedAt as joinedAt,
                   m.lastActiveAt as lastActiveAt
            from WorkspaceMember m, User u, Role r
            where m.workspaceId = :workspaceId and u.id = m.userId and r.id = m.roleId and r.workspaceId = :workspaceId
              and m.status in :statuses and m.roleId in :roleIds
              and (lower(u.displayName) like :pattern escape '!' or lower(u.email) like :pattern escape '!')
              and (:inSection = false
                   or exists (select 1 from SectionMember s where s.sectionId = :sectionId and s.userId = m.userId))
            """,
            countQuery = """
                    select count(m)
                    from WorkspaceMember m, User u
                    where m.workspaceId = :workspaceId and u.id = m.userId
                      and m.status in :statuses and m.roleId in :roleIds
                      and (lower(u.displayName) like :pattern escape '!' or lower(u.email) like :pattern escape '!')
                      and (:inSection = false
                           or exists (select 1 from SectionMember s where s.sectionId = :sectionId and s.userId = m.userId))
                    """)
    Page<MemberRow> findPage(@Param("workspaceId") UUID workspaceId, @Param("statuses") Collection<MemberStatus> statuses,
                             @Param("roleIds") Collection<UUID> roleIds, @Param("pattern") String pattern,
                             @Param("inSection") boolean inSection, @Param("sectionId") UUID sectionId,
                             Pageable pageable);
}
