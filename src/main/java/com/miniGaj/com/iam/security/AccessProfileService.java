package com.miniGaj.com.iam.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;

/**
 * Cached {@link AccessProfile} per user.
 *
 * <p><b>Invalidation contract:</b> anything that changes what a user may do -
 * their roles, their permission overrides, a role's permissions, a permission's
 * status, the user's team/branch - must call one of the {@code evict*} methods.
 * Evictions run after the transaction commits, so a concurrent request cannot
 * re-cache the old state in between. The TTL bounds staleness if one is missed.
 *
 * <p>Account status is deliberately not cached: it is re-read on every request
 * by {@link AuthenticationContextService}, so deactivation is always immediate.
 */
@Service
public class AccessProfileService {

	private final AppUserRepository userRepository;
	private final PermissionResolver permissionResolver;
	private final Cache<Long, AccessProfile> cache;

	private final ObjectProvider<AccessProfileBroadcaster> broadcaster;

	public AccessProfileService(AppUserRepository userRepository, PermissionResolver permissionResolver,
			IamProperties properties, ObjectProvider<AccessProfileBroadcaster> broadcaster) {
		this.userRepository = userRepository;
		this.permissionResolver = permissionResolver;
		this.broadcaster = broadcaster;
		this.cache = Caffeine.newBuilder()
				.expireAfterWrite(properties.authorization().cacheTtl())
				.maximumSize(properties.authorization().cacheMaxSize())
				.build();
	}

	@Transactional(readOnly = true)
	public AccessProfile get(Long userId) {
		return cache.get(userId, this::load);
	}

	/** User-specific change (roles, overrides, team/branch). */
	public void evictUser(Long userId) {
		afterCommit(() -> {
			cache.invalidate(userId);
			broadcaster.ifAvailable(b -> b.publish(String.valueOf(userId)));
		});
	}

	/** Change that may affect many users (role permissions, permission status, role status). */
	public void evictAll() {
		afterCommit(() -> {
			cache.invalidateAll();
			broadcaster.ifAvailable(b -> b.publish(AccessProfileBroadcaster.ALL));
		});
	}

	/** Applies an invalidation received from another instance (no re-broadcast). */
	public void invalidateLocal(String what) {
		if (AccessProfileBroadcaster.ALL.equals(what)) {
			cache.invalidateAll();
		} else {
			try {
				cache.invalidate(Long.valueOf(what));
			} catch (NumberFormatException ignored) {
				// not one of ours
			}
		}
	}

	private AccessProfile load(Long userId) {
		AppUser user = userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
		return new AccessProfile(user.getId(), user.getUserType(),
				user.getTeam() == null ? null : user.getTeam().getId(),
				user.getBranch() == null ? null : user.getBranch().getId(),
				permissionResolver.resolve(userId));
	}

	private static void afterCommit(Runnable action) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					action.run();
				}
			});
		} else {
			action.run();
		}
	}
}
