package com.miniGaj.com.iam.service;

import java.time.Clock;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.EmailVerificationToken;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.mail.AccountEmailService;
import com.miniGaj.com.iam.ratelimit.PerEmailLimit;
import com.miniGaj.com.iam.ratelimit.RateLimitRules;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.EmailVerificationTokenRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class EmailVerificationService {

	private final EmailVerificationTokenRepository tokenRepository;
	private final AppUserRepository userRepository;
	private final OneTimeTokenService oneTimeTokenService;
	private final AccountEmailService accountEmailService;
	private final AuditService auditService;
	private final IamProperties properties;
	private final Clock clock;
	private final PerEmailLimit perEmailLimit;

	/** Issues a fresh verification link (the previous one stops working). */
	@Transactional
	public void sendVerification(AppUser user) {
		String token = oneTimeTokenService.issue(tokenRepository, EmailVerificationToken::new, user,
				properties.tokens().emailVerificationTtl());
		accountEmailService.sendEmailVerification(user, token);
	}

	/** @throws ApiException EMAIL_VERIFICATION_INVALID for unknown, used or expired links */
	@Transactional
	public void verify(String rawToken) {
		EmailVerificationToken token = oneTimeTokenService.redeem(tokenRepository, rawToken,
				ErrorCode.EMAIL_VERIFICATION_INVALID, ErrorCode.EMAIL_VERIFICATION_INVALID);
		AppUser user = token.getUser();
		if (!user.isEmailVerified()) {
			user.setEmailVerified(true);
			user.setEmailVerifiedAt(clock.instant());
			auditService.record(user.getId(), AuditAction.EMAIL_VERIFIED, "USER", user.getId(), null,
					Map.of("email", user.getEmail()));
		}
	}

	/**
	 * Re-sends the link. Silently does nothing for unknown, already verified or
	 * unusable accounts, so the response never reveals whether an email is registered.
	 */
	@Transactional
	public void resend(String email) {
		if (!perEmailLimit.allow(RateLimitRules.EMAIL_RESEND_PER_EMAIL, email)) {
			return; // same generic answer; the inbox is not flooded
		}
		userRepository.findByEmailIgnoreCase(email.trim())
				.filter(user -> !user.isEmailVerified())
				.filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.ifPresent(this::sendVerification);
	}
}
