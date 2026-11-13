package com.miniGaj.com.iam.admin.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.AdminSessionView;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.LoginAttemptFilter;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.LoginAttemptView;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.CreateUserRequest;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.OverrideView;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.PermissionGrant;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.RoleRef;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.UpdateUserRequest;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.UserDetail;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.UserFilter;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.UserSummary;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.config.PhoneAuthProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.Branch;
import com.miniGaj.com.iam.entity.Permission;
import com.miniGaj.com.iam.entity.Role;
import com.miniGaj.com.iam.entity.Team;
import com.miniGaj.com.iam.entity.UserPermission;
import com.miniGaj.com.iam.entity.UserRole;
import com.miniGaj.com.iam.entity.UserSession;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.PermissionEffect;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.BranchRepository;
import com.miniGaj.com.iam.repository.LoginAttemptRepository;
import com.miniGaj.com.iam.repository.PermissionRepository;
import com.miniGaj.com.iam.repository.RoleRepository;
import com.miniGaj.com.iam.repository.TeamRepository;
import com.miniGaj.com.iam.repository.UserPermissionRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;
import com.miniGaj.com.iam.repository.UserSessionRepository;
import com.miniGaj.com.iam.security.AccessProfileService;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.EffectivePermissions;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.PermissionResolver;
import com.miniGaj.com.iam.security.PhoneNumbers;
import com.miniGaj.com.iam.security.ResourceRef;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.iam.service.InvitationService;
import com.miniGaj.com.iam.service.PasswordResetService;
import com.miniGaj.com.iam.service.SessionService;

import lombok.RequiredArgsConstructor;

/**
 * Admin user management. Each method: the controller has already checked the
 * permission; here we check the permission's scope against the target user,
 * apply {@link PrivilegeGuard}, make the change, audit it and evict the
 * permission cache - all in one transaction.
 */
@Service
@RequiredArgsConstructor
public class AdminUserService {

	public static final Map<String, String> SORTABLE = Map.of(
			"createdAt", "createdAt", "email", "email", "firstName", "firstName", "lastName", "lastName",
			"lastLoginAt", "lastLoginAt", "status", "status");

	private static final String REVOKE_REASON = "ADMIN_ACTION";

	private final AppUserRepository userRepository;
	private final RoleRepository roleRepository;
	private final PermissionRepository permissionRepository;
	private final UserRoleRepository userRoleRepository;
	private final UserPermissionRepository userPermissionRepository;
	private final UserSessionRepository sessionRepository;
	private final LoginAttemptRepository loginAttemptRepository;
	private final BranchRepository branchRepository;
	private final TeamRepository teamRepository;
	private final AuthorizationService authorization;
	private final PrivilegeGuard guard;
	private final PermissionResolver permissionResolver;
	private final AccessProfileService accessProfileService;
	private final InvitationService invitationService;
	private final PasswordResetService passwordResetService;
	private final SessionService sessionService;
	private final AuditService auditService;
	private final PhoneAuthProperties phoneProperties;
	private final Clock clock;

	// ------------------------------------------------------------------
	// Read
	// ------------------------------------------------------------------

	@Transactional(readOnly = true)
	public PageResponse<UserSummary> list(UserFilter filter, Pageable pageable) {
		Page<AppUser> page = userRepository.findAll(
				AdminSpecifications.users(filter, authorization.listScope(PermissionCodes.USER_VIEW)), pageable);
		Map<Long, List<Role>> roles = rolesByUser(page.getContent().stream().map(AppUser::getId).toList());
		return PageResponse.of(page, u -> summary(u, roles.getOrDefault(u.getId(), List.of())));
	}

	@Transactional(readOnly = true)
	public UserDetail get(Long userId) {
		AppUser user = load(userId);
		authorization.requireAccess(PermissionCodes.USER_VIEW, ref(user));
		return detail(user);
	}

	// ------------------------------------------------------------------
	// Create / update
	// ------------------------------------------------------------------

	/** Back-office onboarding. There is no other way to create a back-office user. */
	@Transactional
	public UserDetail create(Long actorId, CreateUserRequest request) {
		String email = request.email().trim().toLowerCase();
		if (userRepository.existsByEmailIgnoreCase(email)) {
			throw new ApiException(ErrorCode.DUPLICATE_EMAIL);
		}
		Org org = resolveOrg(request.branchId(), request.teamId());
		authorization.requireAccess(PermissionCodes.USER_CREATE, new ResourceRef(null, org.teamId(), org.branchId()));

		List<Role> roles = loadRoles(request.roleIds());
		if (roles.isEmpty() && authorization.currentUserHas(PermissionCodes.USER_ROLE_ASSIGN)) {
			// A staff member without a role can sign in but do nothing. Inviters who cannot
			// assign roles may still invite; an admin gives the role afterwards.
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Choose at least one role",
					List.of(Map.of("field", "roleIds", "message", "choose at least one role")));
		}
		if (!roles.isEmpty()) {
			authorization.require(PermissionCodes.USER_ROLE_ASSIGN);
			roles.forEach(role -> guard.ensureCanAssignRole(actorId, role, UserType.BACK_OFFICE));
		}
		List<Permission> extras = loadPermissions(request.permissionIds());
		if (!extras.isEmpty()) {
			authorization.require(PermissionCodes.USER_PERMISSION_ASSIGN);
			extras.forEach(p -> guard.ensureCanGrant(actorId, p, PermissionScope.ALL));
		}

		AppUser user = new AppUser();
		user.setFirstName(request.firstName().trim());
		user.setLastName(trimToNull(request.lastName()));
		user.setEmail(email);
		user.setPhone(normalizePhone(request.phone()));
		user.setUserType(UserType.BACK_OFFICE);
		user.setStatus(UserStatus.PENDING_INVITATION);
		user.setBranch(org.branch());
		user.setTeam(org.team());
		user.setCreatedBy(actorId);
		try {
			user = userRepository.saveAndFlush(user);
		} catch (DataIntegrityViolationException e) {
			throw new ApiException(ErrorCode.DUPLICATE_EMAIL);
		}

		for (Role role : roles) {
			userRoleRepository.save(new UserRole(user, role, actorId));
		}
		for (Permission permission : extras) {
			UserPermission grant = new UserPermission();
			grant.setUser(user);
			grant.setPermission(permission);
			grant.setEffect(PermissionEffect.ALLOW);
			grant.setCreatedBy(actorId);
			userPermissionRepository.save(grant);
		}
		auditService.record(actorId, AuditAction.USER_CREATED, "USER", user.getId(), null, values(
				"email", email, "userType", UserType.BACK_OFFICE,
				"roles", roles.stream().map(Role::getName).toList(),
				"permissions", extras.stream().map(Permission::getCode).toList(),
				"branchId", org.branchId(), "teamId", org.teamId()));
		invitationService.invite(user, actorId);
		return detail(user);
	}

	@Transactional
	public UserDetail update(Long actorId, Long userId, UpdateUserRequest request) {
		AppUser user = loadLive(userId);
		authorization.requireAccess(PermissionCodes.USER_UPDATE, ref(user));
		guard.ensureCanManage(actorId, user);

		Org org = resolveOrg(request.branchId(), request.teamId());
		boolean orgChanged = !Objects.equals(org.branchId(), idOf(user.getBranch()))
				|| !Objects.equals(org.teamId(), idOf(user.getTeam()));
		if (orgChanged) {
			if (user.getUserType() == UserType.CUSTOMER && org.branchId() != null) {
				throw new ApiException(ErrorCode.VALIDATION_FAILED, "Customers do not belong to a branch or team");
			}
			// Moving someone (yourself included) changes what their scopes reach.
			guard.ensureNotSelf(actorId, user, "branch or team");
			authorization.requireAccess(PermissionCodes.USER_UPDATE, new ResourceRef(null, org.teamId(), org.branchId()));
		}

		String phone = normalizePhone(request.phone());
		if (user.isPhoneVerified() && !Objects.equals(phone, user.getPhone())) {
			// A verified number is a sign-in id: only its owner changes it, by OTP.
			throw new ApiException(ErrorCode.CONFLICT,
					"This phone number is verified and used to sign in; the user changes it with phone verification");
		}

		Map<String, Object> before = profileValues(user);
		user.setFirstName(request.firstName().trim());
		user.setLastName(trimToNull(request.lastName()));
		user.setPhone(phone);
		user.setBranch(org.branch());
		user.setTeam(org.team());
		Map<String, Object> after = profileValues(user);
		if (!before.equals(after)) {
			auditService.record(actorId, AuditAction.USER_UPDATED, "USER", user.getId(), before, after);
		}
		if (orgChanged) {
			accessProfileService.evictUser(user.getId());
		}
		return detail(user);
	}

	// ------------------------------------------------------------------
	// Account status
	// ------------------------------------------------------------------

	@Transactional
	public UserSummary activate(Long actorId, Long userId) {
		AppUser user = prepareStatusChange(actorId, userId, PermissionCodes.USER_UPDATE);
		if (user.getStatus() != UserStatus.INACTIVE && user.getStatus() != UserStatus.SUSPENDED) {
			throw new ApiException(ErrorCode.CONFLICT, "Only INACTIVE or SUSPENDED users can be activated"
					+ (user.getStatus() == UserStatus.LOCKED ? " (use unlock)" : ""));
		}
		return setStatus(actorId, user, UserStatus.ACTIVE, AuditAction.USER_ACTIVATED, false);
	}

	@Transactional
	public UserSummary deactivate(Long actorId, Long userId) {
		AppUser user = prepareStatusChange(actorId, userId, PermissionCodes.USER_UPDATE);
		if (user.getStatus() == UserStatus.INACTIVE || user.getStatus() == UserStatus.PENDING_INVITATION) {
			throw new ApiException(ErrorCode.CONFLICT, "User is " + user.getStatus());
		}
		guard.ensureNotLastActiveHolder(user, rolesOf(user));
		return setStatus(actorId, user, UserStatus.INACTIVE, AuditAction.USER_DEACTIVATED, true);
	}

	@Transactional
	public UserSummary lock(Long actorId, Long userId) {
		AppUser user = prepareStatusChange(actorId, userId, PermissionCodes.USER_UPDATE);
		if (user.getStatus() != UserStatus.ACTIVE) {
			throw new ApiException(ErrorCode.CONFLICT, "Only ACTIVE users can be locked");
		}
		guard.ensureNotLastActiveHolder(user, rolesOf(user));
		return setStatus(actorId, user, UserStatus.LOCKED, AuditAction.USER_LOCKED, true);
	}

	/** Lifts an admin lock (status LOCKED) and/or a temporary brute-force lock. */
	@Transactional
	public UserSummary unlock(Long actorId, Long userId) {
		AppUser user = prepareStatusChange(actorId, userId, PermissionCodes.USER_UPDATE);
		boolean adminLocked = user.getStatus() == UserStatus.LOCKED;
		if (!adminLocked && !user.isTemporarilyLocked(clock.instant())) {
			throw new ApiException(ErrorCode.CONFLICT, "User is not locked");
		}
		user.setLockedUntil(null);
		user.setFailedLoginAttempts(0);
		if (adminLocked) {
			return setStatus(actorId, user, UserStatus.ACTIVE, AuditAction.USER_UNLOCKED, false);
		}
		auditService.record(actorId, AuditAction.USER_UNLOCKED, "USER", user.getId(),
				Map.of("temporaryLock", true), Map.of("temporaryLock", false));
		return summary(user, rolesOf(user));
	}

	/** Soft delete: the row, its history and audit trail stay; the account is gone for good. */
	@Transactional
	public void delete(Long actorId, Long userId) {
		AppUser user = prepareStatusChange(actorId, userId, PermissionCodes.USER_DELETE);
		guard.ensureNotLastActiveHolder(user, rolesOf(user));
		user.setDeletedAt(clock.instant());
		setStatus(actorId, user, UserStatus.DELETED, AuditAction.USER_DELETED, true);
	}

	// ------------------------------------------------------------------
	// Roles & permission overrides
	// ------------------------------------------------------------------

	@Transactional
	public UserDetail replaceRoles(Long actorId, Long userId, List<Long> roleIds) {
		AppUser user = loadLive(userId);
		authorization.requireAccess(PermissionCodes.USER_ROLE_ASSIGN, ref(user));
		guard.ensureNotSelf(actorId, user, "roles");
		guard.ensureCanManage(actorId, user);

		Map<Long, Role> wanted = loadRoles(roleIds).stream()
				.collect(Collectors.toMap(Role::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
		List<UserRole> current = userRoleRepository.findByUserIdWithRole(user.getId());
		Set<Long> currentIds = current.stream().map(ur -> ur.getRole().getId()).collect(Collectors.toSet());

		List<Role> added = wanted.values().stream().filter(r -> !currentIds.contains(r.getId())).toList();
		List<UserRole> removed = current.stream().filter(ur -> !wanted.containsKey(ur.getRole().getId())).toList();

		added.forEach(role -> guard.ensureCanAssignRole(actorId, role, user.getUserType()));
		List<Role> removedRoles = removed.stream().map(UserRole::getRole).toList();
		removedRoles.forEach(role -> guard.ensureCanEditRole(actorId, role));
		guard.ensureNotLastActiveHolder(user, removedRoles);

		userRoleRepository.deleteAll(removed);
		for (Role role : added) {
			userRoleRepository.save(new UserRole(user, role, actorId));
			auditService.record(actorId, AuditAction.ROLE_ASSIGNED, "USER", user.getId(), null,
					Map.of("role", role.getName()));
		}
		for (Role role : removedRoles) {
			auditService.record(actorId, AuditAction.ROLE_REMOVED, "USER", user.getId(),
					Map.of("role", role.getName()), null);
		}
		accessProfileService.evictUser(user.getId());
		return detail(user);
	}

	/** Replaces the user's ALLOW / DENY overrides with exactly {@code grants}. */
	@Transactional
	public UserDetail replacePermissions(Long actorId, Long userId, List<PermissionGrant> grants) {
		AppUser user = loadLive(userId);
		authorization.requireAccess(PermissionCodes.USER_PERMISSION_ASSIGN, ref(user));
		guard.ensureNotSelf(actorId, user, "permissions");
		guard.ensureCanManage(actorId, user);

		Map<Long, PermissionGrant> wanted = new LinkedHashMap<>();
		for (PermissionGrant grant : grants) {
			if (wanted.putIfAbsent(grant.permissionId(), grant) != null) {
				throw new ApiException(ErrorCode.VALIDATION_FAILED,
						"Permission " + grant.permissionId() + " is listed more than once");
			}
		}
		Map<Long, Permission> permissions = loadPermissions(new ArrayList<>(wanted.keySet())).stream()
				.collect(Collectors.toMap(Permission::getId, Function.identity()));
		Map<Long, UserPermission> current = userPermissionRepository.findByUserIdWithPermission(user.getId()).stream()
				.collect(Collectors.toMap(up -> up.getPermission().getId(), Function.identity()));

		for (PermissionGrant grant : wanted.values()) {
			Permission permission = permissions.get(grant.permissionId());
			PermissionScope scope = grant.effect() == PermissionEffect.DENY ? null : grant.scope();
			UserPermission existing = current.remove(grant.permissionId());
			if (existing != null && existing.getEffect() == grant.effect() && existing.getScope() == scope) {
				continue; // unchanged
			}
			if (grant.effect() == PermissionEffect.ALLOW) {
				if (user.getUserType() == UserType.CUSTOMER) {
					guard.ensureCustomerSafe(permission);
				}
				guard.ensureCanGrant(actorId, permission, scope);
			}
			UserPermission target = existing != null ? existing : new UserPermission();
			Map<String, Object> before = existing == null ? null : overrideValues(existing);
			target.setUser(user);
			target.setPermission(permission);
			target.setEffect(grant.effect());
			target.setScope(scope);
			target.setCreatedBy(actorId);
			userPermissionRepository.save(target);
			auditService.record(actorId, AuditAction.PERMISSION_GRANTED, "USER", user.getId(), before,
					overrideValues(target));
		}
		// Whatever is left was not requested any more.
		for (UserPermission stale : current.values()) {
			auditService.record(actorId, AuditAction.PERMISSION_REVOKED, "USER", user.getId(), overrideValues(stale),
					null);
			userPermissionRepository.delete(stale);
		}
		accessProfileService.evictUser(user.getId());
		return detail(user);
	}

	// ------------------------------------------------------------------
	// Invitation / password
	// ------------------------------------------------------------------

	@Transactional
	public void resendInvitation(Long actorId, Long userId) {
		AppUser user = loadLive(userId);
		authorization.requireAccess(PermissionCodes.USER_CREATE, ref(user));
		guard.ensureCanManage(actorId, user);
		if (user.getStatus() != UserStatus.PENDING_INVITATION) {
			throw new ApiException(ErrorCode.CONFLICT, "User has already accepted the invitation");
		}
		invitationService.invite(user, actorId);
	}

	/** Emails the user a reset link; the admin never sees or sets the password. */
	@Transactional
	public void sendPasswordReset(Long actorId, Long userId) {
		AppUser user = loadLive(userId);
		authorization.requireAccess(PermissionCodes.USER_UPDATE, ref(user));
		guard.ensureCanManage(actorId, user);
		if (user.getStatus() != UserStatus.ACTIVE) {
			throw new ApiException(ErrorCode.CONFLICT, "Password reset is only possible for ACTIVE users");
		}
		if (user.getEmail() == null) {
			throw new ApiException(ErrorCode.CONFLICT, "This user signs in with a phone number and has no email");
		}
		passwordResetService.requestReset(user.getEmail());
	}

	@Transactional
	public UserSummary forcePasswordChange(Long actorId, Long userId) {
		AppUser user = loadLive(userId);
		authorization.requireAccess(PermissionCodes.USER_UPDATE, ref(user));
		guard.ensureNotSelf(actorId, user, "password policy");
		guard.ensureCanManage(actorId, user);
		if (user.getPasswordHash() == null) {
			throw new ApiException(ErrorCode.CONFLICT, "User has no password yet");
		}
		user.setForcePasswordChange(true);
		auditService.record(actorId, AuditAction.USER_UPDATED, "USER", user.getId(),
				Map.of("forcePasswordChange", false), Map.of("forcePasswordChange", true));
		return summary(user, rolesOf(user));
	}

	// ------------------------------------------------------------------
	// Sessions & login history
	// ------------------------------------------------------------------

	@Transactional(readOnly = true)
	public List<AdminSessionView> sessions(Long userId) {
		AppUser user = load(userId);
		authorization.requireAccess(PermissionCodes.USER_SESSION_VIEW, ref(user));
		Instant now = clock.instant();
		return sessionService.activeSessions(user.getId()).stream().map(s -> sessionView(s, now)).toList();
	}

	@Transactional
	public void revokeSession(Long actorId, Long userId, UUID sessionId) {
		AppUser user = load(userId);
		authorization.requireAccess(PermissionCodes.USER_SESSION_REVOKE, ref(user));
		guard.ensureCanManage(actorId, user);
		UserSession session = sessionRepository.findById(sessionId)
				.filter(s -> s.getUser().getId().equals(user.getId()) && s.isActive(clock.instant()))
				.orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND));
		sessionService.revoke(session, REVOKE_REASON);
		auditService.record(actorId, AuditAction.SESSION_REVOKED, "SESSION", sessionId, null,
				Map.of("userId", user.getId(), "revokeReason", REVOKE_REASON));
	}

	@Transactional
	public int revokeAllSessions(Long actorId, Long userId) {
		AppUser user = load(userId);
		authorization.requireAccess(PermissionCodes.USER_SESSION_REVOKE, ref(user));
		guard.ensureCanManage(actorId, user);
		int revoked = revokeEverything(user);
		auditService.record(actorId, AuditAction.SESSION_REVOKED, "USER", user.getId(), null,
				Map.of("sessionsRevoked", revoked, "revokeReason", REVOKE_REASON));
		return revoked;
	}

	@Transactional(readOnly = true)
	public PageResponse<LoginAttemptView> loginHistory(Long userId, Pageable pageable) {
		AppUser user = load(userId);
		authorization.requireAccess(PermissionCodes.USER_SESSION_VIEW, ref(user));
		return PageResponse.of(loginAttemptRepository.findAll(AdminSpecifications.loginAttempts(
				new LoginAttemptFilter(user.getId(), null, null, null, null)), pageable), AdminAuditService::attemptView);
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private AppUser prepareStatusChange(Long actorId, Long userId, String permission) {
		AppUser user = loadLive(userId);
		authorization.requireAccess(permission, ref(user));
		guard.ensureNotSelf(actorId, user, "account status");
		guard.ensureCanManage(actorId, user);
		return user;
	}

	private UserSummary setStatus(Long actorId, AppUser user, UserStatus status, AuditAction action,
			boolean revokeSessions) {
		UserStatus before = user.getStatus();
		user.setStatus(status);
		Map<String, Object> after = new HashMap<>(Map.of("status", status));
		if (revokeSessions) {
			after.put("sessionsRevoked", revokeEverything(user));
		}
		auditService.record(actorId, action, "USER", user.getId(), Map.of("status", before), after);
		return summary(user, rolesOf(user));
	}

	private int revokeEverything(AppUser user) {
		int revoked = sessionService.revokeAll(user.getId(), REVOKE_REASON, null);
		user.setTokenVersion(user.getTokenVersion() + 1);
		return revoked;
	}

	private AppUser load(Long userId) {
		return userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
	}

	/** Not soft-deleted; deleted users are read-only history. */
	private AppUser loadLive(Long userId) {
		AppUser user = load(userId);
		if (user.getStatus() == UserStatus.DELETED) {
			throw new ApiException(ErrorCode.USER_NOT_FOUND);
		}
		return user;
	}

	private List<Role> loadRoles(List<Long> ids) {
		if (ids == null || ids.isEmpty()) {
			return List.of();
		}
		Set<Long> unique = new HashSet<>(ids);
		List<Role> roles = roleRepository.findAllById(unique);
		if (roles.size() != unique.size()) {
			throw new ApiException(ErrorCode.ROLE_NOT_FOUND);
		}
		return roles;
	}

	private List<Permission> loadPermissions(List<Long> ids) {
		if (ids == null || ids.isEmpty()) {
			return List.of();
		}
		Set<Long> unique = new HashSet<>(ids);
		List<Permission> permissions = permissionRepository.findAllById(unique);
		if (permissions.size() != unique.size()) {
			throw new ApiException(ErrorCode.PERMISSION_NOT_FOUND);
		}
		return permissions;
	}

	private record Org(Branch branch, Team team) {
		Long branchId() {
			return branch == null ? null : branch.getId();
		}

		Long teamId() {
			return team == null ? null : team.getId();
		}
	}

	private Org resolveOrg(Long branchId, Long teamId) {
		Team team = teamId == null ? null : teamRepository.findById(teamId)
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Team " + teamId + " not found"));
		Branch branch = branchId == null ? null : branchRepository.findById(branchId)
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Branch " + branchId + " not found"));
		if (team != null) {
			if (branch != null && !branch.getId().equals(team.getBranch().getId())) {
				throw new ApiException(ErrorCode.VALIDATION_FAILED, "Team " + teamId + " is not in branch " + branchId);
			}
			branch = team.getBranch();
		}
		return new Org(branch, team);
	}

	private List<Role> rolesOf(AppUser user) {
		return userRoleRepository.findByUserIdWithRole(user.getId()).stream().map(UserRole::getRole).toList();
	}

	private Map<Long, List<Role>> rolesByUser(List<Long> userIds) {
		if (userIds.isEmpty()) {
			return Map.of();
		}
		return userRoleRepository.findByUserIdsWithRole(userIds).stream().collect(
				Collectors.groupingBy(ur -> ur.getUser().getId(), Collectors.mapping(UserRole::getRole, Collectors.toList())));
	}

	private static ResourceRef ref(AppUser user) {
		return new ResourceRef(user.getId(), idOf(user.getTeam()), idOf(user.getBranch()));
	}

	private static Long idOf(Branch branch) {
		return branch == null ? null : branch.getId();
	}

	private static Long idOf(Team team) {
		return team == null ? null : team.getId();
	}

	private UserSummary summary(AppUser u, List<Role> roles) {
		return new UserSummary(u.getId(), u.getFirstName(), u.getLastName(), u.getEmail(), u.getPhone(),
				u.getUserType(), u.getStatus(), u.isEmailVerified(), u.isTemporarilyLocked(clock.instant()),
				roles.stream().map(Role::getName).sorted().toList(), idOf(u.getBranch()), idOf(u.getTeam()),
				u.getLastLoginAt(), u.getCreatedAt());
	}

	private UserDetail detail(AppUser user) {
		List<Role> roles = rolesOf(user);
		List<OverrideView> overrides = userPermissionRepository.findByUserIdWithPermission(user.getId()).stream()
				.map(up -> new OverrideView(up.getPermission().getId(), up.getPermission().getCode(), up.getEffect(),
						up.getScope()))
				.sorted((a, b) -> a.code().compareTo(b.code()))
				.toList();
		EffectivePermissions effective = permissionResolver.resolve(user.getId());
		Map<String, PermissionScope> scopes = new TreeMap<>(effective.granted());
		return new UserDetail(summary(user, roles), user.isForcePasswordChange(), user.getFailedLoginAttempts(),
				user.getLockedUntil(),
				roles.stream().map(r -> new RoleRef(r.getId(), r.getName())).sorted((a, b) -> a.name().compareTo(b.name())).toList(),
				overrides, effective.granted().keySet(), scopes);
	}

	static AdminSessionView sessionView(UserSession s, Instant now) {
		return new AdminSessionView(s.getId(), s.getUser().getId(), s.getUser().getEmail(), s.getDeviceName(),
				s.getIpAddress(), s.getUserAgent(), s.getLoginMethod(), s.getCreatedAt(), s.getLastUsedAt(),
				s.getExpiresAt(), s.getRevokedAt(), s.getRevokeReason(), s.isActive(now));
	}

	private static Map<String, Object> profileValues(AppUser u) {
		return values("firstName", u.getFirstName(), "lastName", u.getLastName(), "phone", u.getPhone(),
				"branchId", idOf(u.getBranch()), "teamId", idOf(u.getTeam()));
	}

	private static Map<String, Object> overrideValues(UserPermission up) {
		return values("permission", up.getPermission().getCode(), "effect", up.getEffect(), "scope", up.getScope());
	}

	/** Like Map.of but tolerates null values (omitted). */
	private static Map<String, Object> values(Object... keyValues) {
		Map<String, Object> map = new LinkedHashMap<>();
		for (int i = 0; i < keyValues.length; i += 2) {
			if (keyValues[i + 1] != null) {
				map.put((String) keyValues[i], keyValues[i + 1]);
			}
		}
		return map;
	}

	private static String trimToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}

	/** Same E.164 form as every sign-up path, so phone lookups and duplicate checks match. */
	private String normalizePhone(String phone) {
		if (phone == null || phone.isBlank()) {
			return null;
		}
		return PhoneNumbers.normalize(phone, phoneProperties.defaultCountryCode())
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Invalid phone number",
						List.of(Map.of("field", "phone", "message", "is not a valid phone number"))));
	}
}
