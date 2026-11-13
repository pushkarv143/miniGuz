package com.miniGaj.com.iam.security;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.stereotype.Service;

import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.repository.UserPermissionRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;
import com.miniGaj.com.iam.service.AuditService;

import lombok.RequiredArgsConstructor;

/**
 * The single place authorization decisions are made.
 *
 * <pre>
 *   request -> JwtAuthenticationFilter (token, session, account status)
 *           -> @RequirePermission / @authz  (does the user hold the permission?)
 *           -> requireAccess(code, record)  (does its scope reach this record?)
 * </pre>
 *
 * Effective permissions follow {@link PermissionResolver}: USER DENY > USER ALLOW
 * > ROLE > default DENY. Every "no" is audited as PERMISSION_DENIED and surfaces
 * as 403 ACCESS_DENIED (401 if the caller is not authenticated at all).
 */
@Service
@RequiredArgsConstructor
public class AuthorizationService {

	private final AccessProfileService accessProfileService;
	private final AuditService auditService;
	private final UserRoleRepository userRoleRepository;
	private final UserPermissionRepository userPermissionRepository;

	// --- Questions about any user ---------------------------------------

	public boolean hasPermission(Long userId, String permissionCode) {
		return accessProfileService.get(userId).has(permissionCode);
	}

	public Optional<AccessScope> scopeOf(Long userId, String permissionCode) {
		return accessProfileService.get(userId).scopeOf(permissionCode);
	}

	/**
	 * Active employees who effectively hold {@code permissionCode}, with their scope - e.g. to
	 * tell the finance desk whose reach a new refund falls in.
	 */
	public List<AccessScope> activeStaffHolding(String permissionCode) {
		Set<Long> candidates = new TreeSet<>(userRoleRepository.findActiveStaffGranted(permissionCode));
		candidates.addAll(userPermissionRepository.findActiveStaffAllowed(permissionCode));
		return candidates.stream().map(id -> scopeOf(id, permissionCode)).flatMap(Optional::stream).toList();
	}

	// --- The current caller ---------------------------------------------

	/** Non-throwing check; does not audit. Use for optional UI-ish decisions. */
	public boolean currentUserHas(String permissionCode) {
		return CurrentUser.get().map(u -> hasPermission(u.userId(), permissionCode)).orElse(false);
	}

	/** Like {@link #currentUserHas} but audits a denial. Backs {@code @RequirePermission}. */
	public boolean checkCurrentUser(String... permissionCodes) {
		Optional<AuthenticatedUser> caller = CurrentUser.get();
		if (caller.isEmpty()) {
			return false; // anonymous -> Spring Security answers 401
		}
		AccessProfile profile = accessProfileService.get(caller.get().userId());
		boolean allowed = Arrays.stream(permissionCodes).allMatch(profile::has);
		if (!allowed) {
			auditDenied(caller.get().userId(), String.join(",", permissionCodes), null);
		}
		return allowed;
	}

	/** True when the caller holds at least one of the permissions; audits a denial. */
	public boolean checkCurrentUserAny(String... permissionCodes) {
		Optional<AuthenticatedUser> caller = CurrentUser.get();
		if (caller.isEmpty()) {
			return false;
		}
		AccessProfile profile = accessProfileService.get(caller.get().userId());
		boolean allowed = Arrays.stream(permissionCodes).anyMatch(profile::has);
		if (!allowed) {
			auditDenied(caller.get().userId(), String.join("|", permissionCodes), null);
		}
		return allowed;
	}

	/** @throws AuthorizationDeniedException 403 when the caller lacks the permission */
	public void require(String permissionCode) {
		if (!checkCurrentUser(permissionCode)) {
			throw denied();
		}
	}

	/**
	 * Resource-level check: the caller must hold {@code permissionCode} and its
	 * scope must reach {@code resource} (OWN / TEAM / BRANCH / ALL).
	 *
	 * @throws AuthorizationDeniedException 403 otherwise
	 */
	public void requireAccess(String permissionCode, ResourceRef resource) {
		AuthenticatedUser caller = CurrentUser.get().orElseThrow(AuthorizationService::denied);
		AccessScope scope = accessProfileService.get(caller.userId()).scopeOf(permissionCode).orElse(null);
		if (scope == null || !scope.covers(resource)) {
			auditDenied(caller.userId(), permissionCode, resource);
			throw denied();
		}
	}

	/**
	 * Resource-level check with a caller-supplied notion of "reach", for records whose
	 * ownership is not a plain owner / team / branch (e.g. an agent's downline).
	 *
	 * @param reaches   decides whether the caller's scope covers the record
	 * @param resource  description for the audit entry on denial
	 * @return the caller's scope (already checked)
	 * @throws AuthorizationDeniedException 403 when the caller lacks the permission or it does not reach
	 */
	public AccessScope requireScope(String permissionCode, java.util.function.Predicate<AccessScope> reaches,
			String resource) {
		AuthenticatedUser caller = CurrentUser.get().orElseThrow(AuthorizationService::denied);
		AccessScope scope = accessProfileService.get(caller.userId()).scopeOf(permissionCode).orElse(null);
		if (scope == null || !reaches.test(scope)) {
			auditService.recordIndependent(caller.userId(), AuditAction.PERMISSION_DENIED, "PERMISSION", permissionCode,
					null, Map.of("permission", permissionCode, "resource", String.valueOf(resource)));
			throw denied();
		}
		return scope;
	}

	/**
	 * Scope to apply to a list query for {@code permissionCode}, e.g. an agent
	 * listing leads gets {@code OWN} + their user id.
	 *
	 * @throws AuthorizationDeniedException 403 when the caller lacks the permission
	 */
	public AccessScope listScope(String permissionCode) {
		AuthenticatedUser caller = CurrentUser.get().orElseThrow(AuthorizationService::denied);
		return accessProfileService.get(caller.userId()).scopeOf(permissionCode).orElseThrow(() -> {
			auditDenied(caller.userId(), permissionCode, null);
			return denied();
		});
	}

	private void auditDenied(Long userId, String permission, ResourceRef resource) {
		// Independent transaction: the denial is followed by an exception that rolls the caller back.
		auditService.recordIndependent(userId, AuditAction.PERMISSION_DENIED, "PERMISSION", permission, null,
				resource == null ? Map.of("permission", permission)
						: Map.of("permission", permission, "resource", String.valueOf(resource)));
	}

	private static AuthorizationDeniedException denied() {
		return new AuthorizationDeniedException("Access denied");
	}
}
