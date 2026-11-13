package com.miniGaj.com.iam.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.RotatedRefreshToken;
import com.miniGaj.com.iam.entity.UserSession;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.LoginMethod;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.RotatedRefreshTokenRepository;
import com.miniGaj.com.iam.repository.UserSessionRepository;
import com.miniGaj.com.iam.security.SecureTokens;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Device sessions and their refresh tokens.
 *
 * <p>Rotation: each refresh replaces the session's token and remembers the old
 * hash. Presenting a remembered (already rotated) token means it was copied -
 * the legitimate client and the attacker now race - so the whole session is
 * revoked and both must log in again.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {

	public static final String REASON_LOGOUT = "LOGOUT";
	public static final String REASON_LOGOUT_ALL = "LOGOUT_ALL";
	public static final String REASON_TOKEN_REUSE = "TOKEN_REUSE";
	public static final String REASON_PASSWORD_CHANGED = "PASSWORD_CHANGED";
	public static final String REASON_USER_REVOKED = "USER_REVOKED";

	private final UserSessionRepository sessionRepository;
	private final RotatedRefreshTokenRepository rotatedRefreshTokenRepository;
	private final AuditService auditService;
	private final IamProperties properties;
	private final Clock clock;

	/** A session plus the raw refresh token, which is returned to the client once and never stored. */
	public record IssuedSession(UserSession session, String refreshToken) {
	}

	@Transactional
	public IssuedSession create(AppUser user, LoginMethod method, String deviceId, String deviceName) {
		Instant now = clock.instant();
		ClientInfo client = ClientInfo.current();
		String refreshToken = SecureTokens.newToken();

		UserSession session = new UserSession();
		session.setId(UUID.randomUUID());
		session.setUser(user);
		session.setRefreshTokenHash(SecureTokens.hash(refreshToken));
		session.setLoginMethod(method);
		session.setDeviceId(deviceId);
		session.setDeviceName(deviceName);
		session.setIpAddress(client.ipAddress());
		session.setUserAgent(client.userAgent());
		session.setCreatedAt(now);
		session.setLastUsedAt(now);
		session.setExpiresAt(now.plus(properties.jwt().refreshTokenTtl()));
		return new IssuedSession(sessionRepository.save(session), refreshToken);
	}

	/**
	 * Finds the live session for a refresh token, locking it for rotation.
	 * On reuse of a rotated token the session is revoked (committed even though
	 * the caller then fails - callers use noRollbackFor ApiException).
	 *
	 * @throws ApiException REFRESH_TOKEN_INVALID
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public UserSession findForRefresh(String refreshToken) {
		String hash = SecureTokens.hash(refreshToken);
		Optional<UserSession> current = sessionRepository.findForRefresh(hash);
		if (current.isEmpty()) {
			rotatedRefreshTokenRepository.findById(hash).ifPresent(this::handleReuse);
			throw new ApiException(ErrorCode.REFRESH_TOKEN_INVALID);
		}
		UserSession session = current.get();
		if (!session.isActive(clock.instant())) {
			throw new ApiException(ErrorCode.REFRESH_TOKEN_INVALID);
		}
		return session;
	}

	/** Rotates the session's refresh token and slides its expiry. Returns the new raw token. */
	@Transactional
	public String rotate(UserSession session) {
		Instant now = clock.instant();
		rotatedRefreshTokenRepository.save(new RotatedRefreshToken(session.getRefreshTokenHash(), session, now));
		String refreshToken = SecureTokens.newToken();
		session.setRefreshTokenHash(SecureTokens.hash(refreshToken));
		session.setLastUsedAt(now);
		session.setExpiresAt(now.plus(properties.jwt().refreshTokenTtl()));
		return refreshToken;
	}

	@Transactional
	public void revoke(UserSession session, String reason) {
		if (session.getRevokedAt() == null) {
			session.setRevokedAt(clock.instant());
			session.setRevokeReason(reason);
		}
	}

	/** Revokes every live session of the user except {@code keepSessionId} (may be null). */
	@Transactional
	public int revokeAll(Long userId, String reason, UUID keepSessionId) {
		List<UserSession> sessions = sessionRepository.findByUser_IdAndRevokedAtIsNullOrderByLastUsedAtDesc(userId);
		int revoked = 0;
		for (UserSession session : sessions) {
			if (!session.getId().equals(keepSessionId)) {
				revoke(session, reason);
				revoked++;
			}
		}
		return revoked;
	}

	@Transactional(readOnly = true)
	public List<UserSession> activeSessions(Long userId) {
		Instant now = clock.instant();
		return sessionRepository.findByUser_IdAndRevokedAtIsNullOrderByLastUsedAtDesc(userId).stream()
				.filter(s -> s.isActive(now))
				.toList();
	}

	private void handleReuse(RotatedRefreshToken rotated) {
		UserSession session = rotated.getSession();
		Long userId = session.getUser().getId();
		log.warn("Refresh token reuse detected for session {} of user {}; revoking session", session.getId(), userId);
		revoke(session, REASON_TOKEN_REUSE);
		auditService.record(userId, AuditAction.TOKEN_REUSE_DETECTED, "SESSION", session.getId(), null,
				Map.of("revokeReason", REASON_TOKEN_REUSE));
	}
}
