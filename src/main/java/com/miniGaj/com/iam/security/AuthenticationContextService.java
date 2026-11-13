package com.miniGaj.com.iam.security;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.UserSession;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.UserSessionRepository;

import lombok.RequiredArgsConstructor;

/**
 * Turns verified token claims into the request's {@link AuthenticatedUser},
 * re-checking server-side state on every request: the session must still be
 * live, the token version current, and the account active.
 */
@Service
@RequiredArgsConstructor
public class AuthenticationContextService {

	private final UserSessionRepository sessionRepository;
	private final Clock clock;

	@Transactional(readOnly = true)
	public AuthenticatedUser authenticate(JwtService.AccessTokenClaims claims) {
		UserSession session = sessionRepository.findById(claims.sessionId())
				.orElseThrow(() -> new ApiException(ErrorCode.SESSION_REVOKED));
		AppUser user = session.getUser();

		if (!user.getId().equals(claims.userId())) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
		if (!session.isActive(clock.instant()) || user.getTokenVersion() != claims.tokenVersion()) {
			throw new ApiException(ErrorCode.SESSION_REVOKED);
		}
		if (user.getStatus() == UserStatus.LOCKED) {
			throw new ApiException(ErrorCode.ACCOUNT_LOCKED);
		}
		if (user.getStatus() != UserStatus.ACTIVE) {
			throw new ApiException(ErrorCode.ACCOUNT_INACTIVE);
		}
		return new AuthenticatedUser(user.getId(), user.getUserType(), session.getId(), user.getEmail(),
				user.isForcePasswordChange());
	}
}
