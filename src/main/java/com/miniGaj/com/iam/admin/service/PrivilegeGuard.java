package com.miniGaj.com.iam.admin.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.Permission;
import com.miniGaj.com.iam.entity.Role;
import com.miniGaj.com.iam.entity.RolePermission;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.RecordStatus;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.RolePermissionRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;
import com.miniGaj.com.iam.security.AccessProfile;
import com.miniGaj.com.iam.security.AccessProfileService;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.service.AuditService;

import lombok.RequiredArgsConstructor;

/**
 * Anti-privilege-escalation rules for every admin change to who-can-do-what.
 * <ol>
 * <li>Nobody changes their own roles, permissions or account status.</li>
 * <li>You can only hand out access you hold yourself, at no wider scope -
 *     whether by assigning a role, granting an ALLOW, or editing a role.</li>
 * <li>Privileged roles (e.g. SUPER_ADMIN): assigning them, editing them, or
 *     managing anyone who holds one requires USER_PRIVILEGED_MANAGE.</li>
 * <li>Roles only go to users of their user type; customers never receive
 *     administrative permissions.</li>
 * <li>The last active holder of a privileged role cannot lose it.</li>
 * </ol>
 * Violations are 403 ACCESS_DENIED (rules 1-3) or 400/409 (4-5), and audited.
 */
@Component
@RequiredArgsConstructor
public class PrivilegeGuard {

	/** Modules whose permissions administer the platform itself - never for customers. */
	static final Set<String> ADMINISTRATIVE_MODULES = Set.of("USER", "ROLE", "AUDIT", "SETTINGS");

	private final AccessProfileService accessProfileService;
	private final UserRoleRepository userRoleRepository;
	private final RolePermissionRepository rolePermissionRepository;
	private final AuditService auditService;

	public void ensureNotSelf(Long actorId, AppUser target, String what) {
		if (actorId.equals(target.getId())) {
			throw deny(actorId, "You cannot change your own " + what, target);
		}
	}

	public boolean isPrivileged(AppUser user) {
		return userRoleRepository.findByUserIdWithRole(user.getId()).stream()
				.anyMatch(ur -> ur.getRole().isPrivileged());
	}

	/** Anyone holding a privileged role can only be managed by someone with USER_PRIVILEGED_MANAGE. */
	public void ensureCanManage(Long actorId, AppUser target) {
		if (isPrivileged(target) && !profile(actorId).has(PermissionCodes.USER_PRIVILEGED_MANAGE)) {
			throw deny(actorId, "Managing a privileged user requires " + PermissionCodes.USER_PRIVILEGED_MANAGE, target);
		}
	}

	public void ensureCanEditRole(Long actorId, Role role) {
		if (role.isPrivileged() && !profile(actorId).has(PermissionCodes.USER_PRIVILEGED_MANAGE)) {
			throw deny(actorId, "Changing a privileged role requires " + PermissionCodes.USER_PRIVILEGED_MANAGE, role);
		}
	}

	/** May the actor give {@code role} to a user of {@code targetType}? */
	public void ensureCanAssignRole(Long actorId, Role role, UserType targetType) {
		if (role.getUserType() != targetType) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED,
					"Role " + role.getName() + " is for " + role.getUserType() + " users");
		}
		if (role.getStatus() != RecordStatus.ACTIVE) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Role " + role.getName() + " is inactive");
		}
		ensureCanEditRole(actorId, role);
		for (RolePermission rp : rolePermissionRepository.findByRoleIdsWithPermission(List.of(role.getId()))) {
			ensureCanGrant(actorId, rp.getPermission(), rp.getScope());
		}
	}

	/** May the actor hand out {@code permission} at {@code scope} (null = ALL)? */
	public void ensureCanGrant(Long actorId, Permission permission, PermissionScope scope) {
		PermissionScope requested = scope == null ? PermissionScope.ALL : scope;
		AccessScope own = profile(actorId).scopeOf(permission.getCode()).orElse(null);
		if (own == null || own.scope().compareTo(requested) < 0) {
			throw deny(actorId, "You cannot grant " + permission.getCode() + " at scope " + requested
					+ " because you do not hold it at that scope", permission);
		}
	}

	/** Customers (and customer roles) never get administrative permissions. */
	public void ensureCustomerSafe(Permission permission) {
		if (ADMINISTRATIVE_MODULES.contains(permission.getModule())) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED,
					permission.getCode() + " is an administrative permission and cannot be given to customers");
		}
	}

	/** Blocks removing / disabling the last ACTIVE holder of any privileged role in {@code roles}. */
	public void ensureNotLastActiveHolder(AppUser target, Collection<Role> roles) {
		if (target.getStatus() != UserStatus.ACTIVE) {
			return;
		}
		for (Role role : roles) {
			if (role.isPrivileged() && userRoleRepository.countActiveHolders(role.getId()) <= 1) {
				throw new ApiException(ErrorCode.CONFLICT,
						"This is the last active " + role.getName() + "; assign the role to someone else first");
			}
		}
	}

	private AccessProfile profile(Long actorId) {
		return accessProfileService.get(actorId);
	}

	private ApiException deny(Long actorId, String reason, Object subject) {
		auditService.recordIndependent(actorId, AuditAction.PERMISSION_DENIED, subject.getClass().getSimpleName(),
				idOf(subject), null, Map.of("reason", reason));
		return new ApiException(ErrorCode.ACCESS_DENIED, reason);
	}

	private static Object idOf(Object subject) {
		if (subject instanceof AppUser u) return u.getId();
		if (subject instanceof Role r) return r.getId();
		if (subject instanceof Permission p) return p.getCode();
		return null;
	}
}
