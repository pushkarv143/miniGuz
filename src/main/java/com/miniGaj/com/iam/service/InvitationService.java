package com.miniGaj.com.iam.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.dto.InvitationDetailsResponse;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.InvitationToken;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.mail.AccountEmailService;
import com.miniGaj.com.iam.repository.InvitationTokenRepository;

import lombok.RequiredArgsConstructor;

/**
 * Back-office onboarding: an admin creates a PENDING_INVITATION user (phase 5
 * admin API), the user gets an emailed link, opens it, sets a password and the
 * account becomes ACTIVE. There is no public back-office sign-up.
 */
@Service
@RequiredArgsConstructor
public class InvitationService {

	private final InvitationTokenRepository tokenRepository;
	private final OneTimeTokenService oneTimeTokenService;
	private final PasswordService passwordService;
	private final AccountEmailService accountEmailService;
	private final AuditService auditService;
	private final IamProperties properties;
	private final Clock clock;
	private final ObjectProvider<InvitationGate> gates;

	/** Sends (or re-sends) the invitation; any earlier link stops working. */
	@Transactional
	public void invite(AppUser user, Long invitedBy) {
		if (user.getUserType() != UserType.BACK_OFFICE || user.getStatus() != UserStatus.PENDING_INVITATION) {
			throw new ApiException(ErrorCode.CONFLICT, "Only pending back-office users can be invited");
		}
		requireNotBlocked(user);
		String token = oneTimeTokenService.issue(tokenRepository, () -> {
			InvitationToken t = new InvitationToken();
			t.setCreatedBy(invitedBy);
			return t;
		}, user, properties.tokens().invitationTtl());
		accountEmailService.sendInvitation(user, token);
		auditService.record(invitedBy, AuditAction.USER_INVITED, "USER", user.getId(), null,
				Map.of("email", user.getEmail()));
	}

	/** Lets the activation page greet the user before they choose a password. Does not consume the link. */
	@Transactional
	public InvitationDetailsResponse validate(String rawToken) {
		AppUser user = pendingUser(lookup(rawToken));
		return new InvitationDetailsResponse(user.getEmail(), user.getFirstName(), user.getLastName());
	}

	/** Sets the password, activates the account and consumes the link. */
	@Transactional
	public void accept(String rawToken, String password) {
		AppUser user = pendingUser(lookup(rawToken));
		passwordService.setInitialPassword(user, password);
		oneTimeTokenService.redeem(tokenRepository, rawToken, ErrorCode.INVALID_INVITATION, ErrorCode.INVITATION_EXPIRED);

		Instant now = clock.instant();
		user.setStatus(UserStatus.ACTIVE);
		user.setEmailVerified(true); // the link proved control of the inbox
		user.setEmailVerifiedAt(now);
		auditService.record(user.getId(), AuditAction.INVITATION_ACCEPTED, "USER", user.getId(),
				Map.of("status", UserStatus.PENDING_INVITATION), Map.of("status", UserStatus.ACTIVE));
	}

	private InvitationToken lookup(String rawToken) {
		return oneTimeTokenService.peek(tokenRepository, rawToken, ErrorCode.INVALID_INVITATION,
				ErrorCode.INVITATION_EXPIRED);
	}

	private AppUser pendingUser(InvitationToken token) {
		AppUser user = token.getUser();
		if (user.getStatus() != UserStatus.PENDING_INVITATION) {
			throw new ApiException(ErrorCode.INVALID_INVITATION);
		}
		// An earlier link must not activate an account another module has since held back.
		requireNotBlocked(user);
		return user;
	}

	private void requireNotBlocked(AppUser user) {
		gates.orderedStream()
				.map(gate -> gate.blockReason(user.getId()))
				.flatMap(java.util.Optional::stream)
				.findFirst()
				.ifPresent(reason -> {
					throw new ApiException(ErrorCode.CONFLICT, reason);
				});
	}
}
