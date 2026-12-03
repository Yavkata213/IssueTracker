package me.yavor.issuetracker.data.services.workspace;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.workspace.WorkspaceResponse;
import me.yavor.issuetracker.data.dtos.workspace.WorkspaceSummaryResponse;
import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.entities.workspace.Permission;
import me.yavor.issuetracker.data.entities.workspace.Role;
import me.yavor.issuetracker.data.entities.workspace.RolePermission;
import me.yavor.issuetracker.data.entities.workspace.Workspace;
import me.yavor.issuetracker.data.entities.workspace.WorkspaceMember;
import me.yavor.issuetracker.data.enums.AuditTargetType;
import me.yavor.issuetracker.data.enums.MemberStatus;
import me.yavor.issuetracker.data.enums.PermissionKey;
import me.yavor.issuetracker.data.enums.RoleScope;
import me.yavor.issuetracker.data.enums.WorkspaceAuditAction;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.data.repositories.workspace.MemberCount;
import me.yavor.issuetracker.data.repositories.workspace.PermissionRepository;
import me.yavor.issuetracker.data.repositories.workspace.RolePermissionKey;
import me.yavor.issuetracker.data.repositories.workspace.RolePermissionRepository;
import me.yavor.issuetracker.data.repositories.workspace.RoleRepository;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceMemberRepository;
import me.yavor.issuetracker.data.repositories.workspace.WorkspaceRepository;
import me.yavor.issuetracker.data.services.audit.AuditLogService;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.UnauthenticatedException;
import me.yavor.issuetracker.utils.exceptions.impl.technical.TechnicalResourceNotFoundException;
import me.yavor.issuetracker.utils.threading.LockManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Creating a workspace and listing the workspaces of the signed-in user. */
@Service
@RequiredArgsConstructor
public class WorkspaceService {
    /** Most workspaces one account can own. The frontend applies the same limit. */
    static final int MAX_OWNED_WORKSPACES = 5;
    private static final String SIGN_IN = "Please sign in.";

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionRepository permissionRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;
    private final TransactionTemplate transactionTemplate;
    private final LockManager lockManager;

    /**
     * Creates a workspace owned by the user. In one transaction it also creates the Owner and Member
     * roles with their permissions and the owner's membership; sections and everything in them are
     * made later by the people who use the workspace.
     *
     * <p>The user's lock makes the limit on owned workspaces hold when several requests arrive at once.
     * A slug taken by someone else at the same moment ends in the unique index (HTTP 409).
     */
    public WorkspaceResponse create(UUID userId, String name, String slug, String clientIp) {
        String cleanName = WorkspaceInput.requireName(name);
        String cleanSlug = WorkspaceInput.requireSlug(slug);

        lockManager.lock(User.class, userId);
        try {
            return transactionTemplate.execute(status -> createLocked(userId, cleanName, cleanSlug, clientIp));
        } finally {
            lockManager.markAsCompleted(User.class, userId);
        }
    }

    /** Runs under the user's lock and reads everything again. */
    private WorkspaceResponse createLocked(UUID userId, String name, String slug, String clientIp) {
        userRepository.findById(userId).filter(User::isActive)
                .orElseThrow(() -> new UnauthenticatedException(SIGN_IN));

        if (workspaceRepository.countByOwnerId(userId) >= MAX_OWNED_WORKSPACES) {
            throw new InvalidInputException("You can own at most %d workspaces.".formatted(MAX_OWNED_WORKSPACES));
        }

        if (workspaceRepository.existsBySlug(slug)) {
            throw new InvalidInputException("This URL is already used by another workspace.", "slug");
        }

        Workspace workspace = new Workspace();
        workspace.setName(name);
        workspace.setSlug(slug);
        workspace.setOwnerId(userId);

        workspaceRepository.saveAndFlush(workspace);

        Map<String, UUID> catalog = permissionRepository.findByScopeOrderBySortOrder(RoleScope.WORKSPACE).stream()
                .collect(Collectors.toMap(Permission::getPermissionKey, Permission::getId));

        Role owner = createRole(workspace.getId(), DefaultWorkspaceRoles.OWNER_NAME,
                DefaultWorkspaceRoles.OWNER_DESCRIPTION, true, DefaultWorkspaceRoles.ownerPermissions(), catalog);

        Role member = createRole(workspace.getId(), DefaultWorkspaceRoles.MEMBER_NAME,
                DefaultWorkspaceRoles.MEMBER_DESCRIPTION, false, DefaultWorkspaceRoles.memberPermissions(), catalog);

        workspace.setDefaultRoleId(member.getId());

        WorkspaceMember ownerMembership = new WorkspaceMember();
        ownerMembership.setWorkspaceId(workspace.getId());
        ownerMembership.setUserId(userId);
        ownerMembership.setRoleId(owner.getId());

        workspaceMemberRepository.save(ownerMembership);

        auditLogService.workspaceEvent(workspace.getId(), userId, WorkspaceAuditAction.WORKSPACE_CREATED,
                AuditTargetType.WORKSPACE, workspace.getId(), clientIp);

        return WorkspaceResponse.of(workspace);
    }

    private Role createRole(UUID workspaceId, String name, String description, boolean system,
                            List<PermissionKey> permissions, Map<String, UUID> catalog) {
        Role role = new Role();
        role.setWorkspaceId(workspaceId);
        role.setScope(RoleScope.WORKSPACE);
        role.setName(name);
        role.setDescription(description);
        role.setSystem(system);
        roleRepository.saveAndFlush(role);

        rolePermissionRepository.saveAll(permissions.stream()
                .map(permission -> new RolePermission(role.getId(), catalogId(catalog, permission)))
                .toList());

        return role;
    }

    private static UUID catalogId(Map<String, UUID> catalog, PermissionKey permission) {
        UUID id = catalog.get(permission.key());

        if (id == null) {
            throw new TechnicalResourceNotFoundException(
                    "The permission catalog has no entry for %s".formatted(permission.key()));
        }

        return id;
    }

    /**
     * The workspaces the user is an active member of, each with their role and permissions in it.
     * A token can outlive its account: a closed account is treated as signed out.
     */
    @Transactional(readOnly = true)
    public List<WorkspaceSummaryResponse> listFor(UUID userId) {
        userRepository.findById(userId).filter(User::isActive)
                .orElseThrow(() -> new UnauthenticatedException(SIGN_IN));

        List<WorkspaceMember> memberships = workspaceMemberRepository.findByUserIdAndStatus(userId, MemberStatus.ACTIVE);

        if (memberships.isEmpty()) {
            return List.of();
        }

        Set<UUID> workspaceIds = memberships.stream().map(WorkspaceMember::getWorkspaceId).collect(Collectors.toSet());

        Set<UUID> roleIds = memberships.stream().map(WorkspaceMember::getRoleId).collect(Collectors.toSet());

        Map<UUID, Role> roles = roleRepository.findByIdInAndWorkspaceIdIn(roleIds, workspaceIds).stream()
                .collect(Collectors.toMap(Role::getId, Function.identity()));

        Map<UUID, Long> counts = workspaceMemberRepository.countByWorkspaceIds(workspaceIds).stream()
                .collect(Collectors.toMap(MemberCount::getWorkspaceId, MemberCount::getMembers));

        Map<UUID, List<String>> permissions = permissionKeysByRole(roleIds);

        Map<UUID, WorkspaceMember> membershipOf = memberships.stream()
                .collect(Collectors.toMap(WorkspaceMember::getWorkspaceId, Function.identity()));

        return workspaceRepository.findAllById(workspaceIds).stream()
                .sorted(Comparator.comparing(Workspace::getName, String.CASE_INSENSITIVE_ORDER))
                .map(workspace -> {
                    WorkspaceMember membership = membershipOf.get(workspace.getId());

                    Role role = roles.get(membership.getRoleId());

                    return WorkspaceSummaryResponse.of(workspace, counts.getOrDefault(workspace.getId(), 0L),
                            role == null
                                    ? ""
                                    : role.getName(),
                            permissions.getOrDefault(membership.getRoleId(), List.of()));
                })
                .toList();
    }

    private Map<UUID, List<String>> permissionKeysByRole(Collection<UUID> roleIds) {
        return rolePermissionRepository.findKeysByRoleIds(roleIds).stream()
                .collect(Collectors.groupingBy(RolePermissionKey::getRoleId,
                        Collectors.mapping(RolePermissionKey::getPermissionKey, Collectors.toList())));
    }
}
