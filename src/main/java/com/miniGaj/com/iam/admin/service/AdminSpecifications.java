package com.miniGaj.com.iam.admin.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.data.jpa.domain.Specification;

import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.AuditFilter;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.LoginAttemptFilter;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.UserFilter;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.AuditLog;
import com.miniGaj.com.iam.entity.LoginAttempt;
import com.miniGaj.com.iam.entity.UserRole;
import com.miniGaj.com.iam.entity.UserSession;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.security.AccessScope;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

/** JPA criteria for the admin list endpoints. All values are bound parameters (no SQL injection). */
final class AdminSpecifications {

	private AdminSpecifications() {
	}

	static Specification<AppUser> users(UserFilter filter, AccessScope scope) {
		return (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (filter.search() != null && !filter.search().isBlank()) {
				String like = "%" + escapeLike(filter.search().trim().toLowerCase(Locale.ROOT)) + "%";
				where.add(cb.or(
						cb.like(cb.lower(root.get("email")), like, '\\'),
						cb.like(cb.lower(root.get("firstName")), like, '\\'),
						cb.like(cb.lower(root.get("lastName")), like, '\\')));
			}
			// Deleted users are hidden unless explicitly asked for.
			where.add(filter.status() != null ? cb.equal(root.get("status"), filter.status())
					: cb.notEqual(root.get("status"), UserStatus.DELETED));
			if (filter.userType() != null) {
				where.add(cb.equal(root.get("userType"), filter.userType()));
			}
			if (filter.branchId() != null) {
				where.add(cb.equal(root.get("branch").get("id"), filter.branchId()));
			}
			if (filter.roleId() != null) {
				Subquery<Long> holders = query.subquery(Long.class);
				Root<UserRole> ur = holders.from(UserRole.class);
				holders.select(ur.get("user").get("id")).where(cb.equal(ur.get("role").get("id"), filter.roleId()));
				where.add(root.get("id").in(holders));
			}
			if (filter.createdFrom() != null) {
				where.add(cb.greaterThanOrEqualTo(root.get("createdAt"), filter.createdFrom()));
			}
			if (filter.createdTo() != null) {
				where.add(cb.lessThan(root.get("createdAt"), filter.createdTo()));
			}
			Predicate visible = within(scope, root, cb);
			if (visible != null) {
				where.add(visible);
			}
			return cb.and(where.toArray(Predicate[]::new));
		};
	}

	/** Restricts a user list to what the caller's scope reaches (null = no restriction). */
	private static Predicate within(AccessScope scope, Root<AppUser> root, CriteriaBuilder cb) {
		if (scope.scope() == PermissionScope.ALL) {
			return null;
		}
		List<Predicate> any = new ArrayList<>();
		any.add(cb.equal(root.get("id"), scope.userId()));
		if (scope.scope().compareTo(PermissionScope.TEAM) >= 0 && scope.teamId() != null) {
			any.add(cb.equal(root.get("team").get("id"), scope.teamId()));
		}
		if (scope.scope().compareTo(PermissionScope.BRANCH) >= 0 && scope.branchId() != null) {
			any.add(cb.equal(root.get("branch").get("id"), scope.branchId()));
		}
		return cb.or(any.toArray(Predicate[]::new));
	}

	static Specification<AuditLog> auditLogs(AuditFilter filter) {
		return (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (filter.actorUserId() != null) where.add(cb.equal(root.get("actorUserId"), filter.actorUserId()));
			if (filter.action() != null) where.add(cb.equal(root.get("action"), filter.action()));
			if (filter.entityType() != null) where.add(cb.equal(root.get("entityType"), filter.entityType()));
			if (filter.entityId() != null) where.add(cb.equal(root.get("entityId"), filter.entityId()));
			addRange(where, cb, root.get("createdAt"), filter.from(), filter.to());
			return cb.and(where.toArray(Predicate[]::new));
		};
	}

	static Specification<LoginAttempt> loginAttempts(LoginAttemptFilter filter) {
		return (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (filter.userId() != null) where.add(cb.equal(root.get("userId"), filter.userId()));
			if (filter.email() != null && !filter.email().isBlank()) {
				where.add(cb.equal(cb.lower(root.get("email")), filter.email().trim().toLowerCase(Locale.ROOT)));
			}
			if (filter.success() != null) where.add(cb.equal(root.get("success"), filter.success()));
			addRange(where, cb, root.get("createdAt"), filter.from(), filter.to());
			return cb.and(where.toArray(Predicate[]::new));
		};
	}

	static Specification<UserSession> sessions(Long userId, boolean activeOnly, java.time.Instant now) {
		return (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (userId != null) where.add(cb.equal(root.get("user").get("id"), userId));
			if (activeOnly) {
				where.add(cb.isNull(root.get("revokedAt")));
				where.add(cb.greaterThan(root.get("expiresAt"), now));
			}
			return cb.and(where.toArray(Predicate[]::new));
		};
	}

	private static void addRange(List<Predicate> where, CriteriaBuilder cb, Path<java.time.Instant> field,
			java.time.Instant from, java.time.Instant to) {
		if (from != null) where.add(cb.greaterThanOrEqualTo(field, from));
		if (to != null) where.add(cb.lessThan(field, to));
	}

	private static String escapeLike(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}
}
