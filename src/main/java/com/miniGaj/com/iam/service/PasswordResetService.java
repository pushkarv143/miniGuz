package com.miniGaj.com.iam.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.PasswordResetToken;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.mail.AccountEmailService;
import com.miniGaj.com.iam.ratelimit.PerEmailLimit;
import com.miniGaj.com.iam.ratelimit.RateLimitRules;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.PasswordResetTokenRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PasswordResetService {

	private final PasswordResetTokenRepository tokenRepository;
	private final AppUserRepository userRepository;
	private final OneTimeTokenService oneTimeTokenService;
	private final PasswordService passwordService;
	private final SessionService sessionService;
	private final AccountEmailService accountEmailService;
	private final AuditService auditService;
	private final IamProperties properties;
	private final Clock clock;
	private final PerEmailLimit perEmailLimit;

	/**
	 * Emails a reset link when the address belongs to an active account. The
	 * caller always gets the same generic answer, whether or not anything was sent.
	 */
	@Transactional
	public void requestReset(String email) {
		if (!perEmailLimit.allow(RateLimitRules.PASSWORD_FORGOT_PER_EMAIL, email)) {
			return; // same generic answer; the inbox is not flooded
		}
		userRepository.findByEmailIgnoreCase(email.trim())
				.filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.ifPresent(user -> {
					String token = oneTimeTokenService.issue(tokenRepository, () -> {
						PasswordResetToken t = new PasswordResetToken();
						t.setRequestedIp(ClientInfo.current().ipAddress());
						return t;
					}, user, properties.tokens().passwordResetTtl());
					accountEmailService.sendPasswordReset(user, token);
					auditService.record(user.getId(), AuditAction.PASSWORD_RESET_REQUESTED, "USER", user.getId(),
							null, null);
				});
	}

	/**
	 * Sets a new password from a reset link. Clears any brute-force lock, signs the
	 * user out everywhere (whoever knew the old password loses access) and marks
	 * the email verified, since the link proved control of the inbox.
	 */
	@Transactional
	public void reset(String rawToken, String newPassword) {
		PasswordResetToken token = oneTimeTokenService.peek(tokenRepository, rawToken,
				ErrorCode.PASSWORD_RESET_INVALID, ErrorCode.PASSWORD_RESET_EXPIRED);
		AppUser user = token.getUser();
		if (user.getStatus() != UserStatus.ACTIVE) {
			throw new ApiException(ErrorCode.PASSWORD_RESET_INVALID);
		}

		// A rejected password rolls everything back, so the link stays usable for another try.
		passwordService.changePassword(user, newPassword);
		oneTimeTokenService.redeem(tokenRepository, rawToken,
				ErrorCode.PASSWORD_RESET_INVALID, ErrorCode.PASSWORD_RESET_EXPIRED);

		Instant now = clock.instant();
		user.setFailedLoginAttempts(0);
		user.setLockedUntil(null);
		if (!user.isEmailVerified()) {
			user.setEmailVerified(true);
			user.setEmailVerifiedAt(now);
		}
		int revoked = sessionService.revokeAll(user.getId(), SessionService.REASON_PASSWORD_CHANGED, null);
		user.setTokenVersion(user.getTokenVersion() + 1);
		auditService.record(user.getId(), AuditAction.PASSWORD_RESET, "USER", user.getId(), null,
				Map.of("sessionsRevoked", revoked));
	}
}
