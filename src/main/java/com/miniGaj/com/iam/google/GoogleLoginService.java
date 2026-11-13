package com.miniGaj.com.iam.google;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.dto.AuthTokensResponse;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.OAuthAccount;
import com.miniGaj.com.iam.entity.OAuthLoginCode;
import com.miniGaj.com.iam.entity.Role;
import com.miniGaj.com.iam.entity.UserRole;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.SignupChannel;
import com.miniGaj.com.iam.enums.AuthProvider;
import com.miniGaj.com.iam.enums.LoginMethod;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.OAuthAccountRepository;
import com.miniGaj.com.iam.repository.OAuthLoginCodeRepository;
import com.miniGaj.com.iam.repository.RoleRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;
import com.miniGaj.com.iam.security.SystemRoles;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.iam.service.AuthService;
import com.miniGaj.com.iam.service.LoginAttemptService;
import com.miniGaj.com.iam.service.OneTimeTokenService;
import com.miniGaj.com.iam.service.SessionService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Maps a verified Google identity onto a CUSTOMER account:
 * <ol>
 * <li>known Google subject -> that user;</li>
 * <li>else an existing customer with the same (Google-verified) email -> link it;</li>
 * <li>else a new customer.</li>
 * </ol>
 * Never signs in or creates a back-office user. The result is a short-lived,
 * single-use login code the frontend exchanges for tokens.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleLoginService {

	private final AppUserRepository userRepository;
	private final OAuthAccountRepository oauthAccountRepository;
	private final OAuthLoginCodeRepository loginCodeRepository;
	private final RoleRepository roleRepository;
	private final UserRoleRepository userRoleRepository;
	private final OneTimeTokenService oneTimeTokenService;
	private final SessionService sessionService;
	private final LoginAttemptService loginAttemptService;
	private final AuthService authService;
	private final AuditService auditService;
	private final IamProperties properties;
	private final Clock clock;

	/** @return raw single-use login code for the frontend */
	@Transactional(noRollbackFor = ApiException.class)
	public String signIn(GoogleIdentity identity) {
		AppUser user = resolveCustomer(identity);
		ensureCanSignIn(user);
		return oneTimeTokenService.issue(loginCodeRepository, OAuthLoginCode::new, user,
				properties.google().loginCodeTtl());
	}

	/** Redeems the login code for tokens (opens the session). */
	@Transactional
	public AuthTokensResponse exchange(String loginCode, String deviceId, String deviceName) {
		OAuthLoginCode code = oneTimeTokenService.redeem(loginCodeRepository, loginCode,
				ErrorCode.GOOGLE_LOGIN_CODE_INVALID, ErrorCode.GOOGLE_LOGIN_CODE_INVALID);
		AppUser user = code.getUser();
		ensureCanSignIn(user); // the account may have changed in the seconds since
		return authService.completeLogin(user, LoginMethod.GOOGLE, deviceId, deviceName);
	}

	private AppUser resolveCustomer(GoogleIdentity identity) {
		Instant now = clock.instant();
		Optional<OAuthAccount> linked = oauthAccountRepository.findByProviderAndProviderUserId(AuthProvider.GOOGLE,
				identity.subject());
		if (linked.isPresent()) {
			OAuthAccount account = linked.get();
			account.setLastLoginAt(now);
			account.setProviderEmail(identity.email());
			return account.getUser();
		}

		Optional<AppUser> byEmail = userRepository.findByEmailIgnoreCase(identity.email());
		if (byEmail.isPresent()) {
			AppUser user = byEmail.get();
			if (user.getUserType() != UserType.CUSTOMER) {
				loginAttemptService.failure(user.getId(), identity.email(), LoginMethod.GOOGLE, "NOT_A_CUSTOMER");
				throw new ApiException(ErrorCode.GOOGLE_ACCOUNT_NOT_ALLOWED,
						"Employees sign in through the back-office login, not Google");
			}
			ensureCanSignIn(user); // refuse before touching an inactive / locked account
			if (!user.isEmailVerified()) {
				claimUnverifiedAccount(user, now);
			}
			link(user, identity, now);
			return user;
		}

		return createCustomer(identity, now);
	}

	/**
	 * Someone registered this email with a password but never proved they own it;
	 * Google just proved the real owner is here. Drop the unproven password and
	 * any sessions, so a pre-registered account cannot be used to hijack the owner.
	 */
	private void claimUnverifiedAccount(AppUser user, Instant now) {
		log.warn("Google sign-in claimed unverified account {}; clearing its password and sessions", user.getId());
		boolean hadPassword = user.getPasswordHash() != null;
		user.setPasswordHash(null);
		user.setEmailVerified(true);
		user.setEmailVerifiedAt(now);
		int revoked = sessionService.revokeAll(user.getId(), "UNVERIFIED_ACCOUNT_CLAIMED", null);
		user.setTokenVersion(user.getTokenVersion() + 1);
		auditService.record(user.getId(), AuditAction.EMAIL_VERIFIED, "USER", user.getId(), null,
				Map.of("via", "GOOGLE", "passwordCleared", hadPassword, "sessionsRevoked", revoked));
	}

	private AppUser createCustomer(GoogleIdentity identity, Instant now) {
		Role customerRole = roleRepository.findByName(SystemRoles.CUSTOMER)
				.orElseThrow(() -> new IllegalStateException("CUSTOMER role missing - did the migrations run?"));
		AppUser user = new AppUser();
		user.setFirstName(firstNameOf(identity));
		user.setLastName(blankToNull(identity.familyName()));
		user.setEmail(identity.email());
		user.setUserType(UserType.CUSTOMER);
		user.setStatus(UserStatus.ACTIVE);
		user.setEmailVerified(true);
		user.setEmailVerifiedAt(now);
		user = userRepository.save(user); // no password: Google-only until they set one via "forgot password"
		userRoleRepository.save(new UserRole(user, customerRole, null));
		auditService.record(user.getId(), AuditAction.USER_CREATED, "USER", user.getId(), null,
				Map.of("email", user.getEmail(), "userType", UserType.CUSTOMER,
						"roles", List.of(SystemRoles.CUSTOMER), "source", "GOOGLE"));
		link(user, identity, now);
		// The Google button is shown under "By continuing you accept the Terms and Privacy Policy".
		authService.publishRegistered(user, SignupChannel.WEB, null, true, false, null);
		return user;
	}

	private void link(AppUser user, GoogleIdentity identity, Instant now) {
		OAuthAccount account = new OAuthAccount();
		account.setUser(user);
		account.setProvider(AuthProvider.GOOGLE);
		account.setProviderUserId(identity.subject());
		account.setProviderEmail(identity.email());
		account.setLastLoginAt(now);
		oauthAccountRepository.save(account);
		auditService.record(user.getId(), AuditAction.OAUTH_ACCOUNT_LINKED, "USER", user.getId(), null,
				Map.of("provider", AuthProvider.GOOGLE, "providerEmail", identity.email()));
	}

	private void ensureCanSignIn(AppUser user) {
		if (user.getUserType() != UserType.CUSTOMER) {
			throw new ApiException(ErrorCode.GOOGLE_ACCOUNT_NOT_ALLOWED);
		}
		if (user.getStatus() == UserStatus.LOCKED) {
			loginAttemptService.failure(user.getId(), user.getEmail(), LoginMethod.GOOGLE, LoginAttemptService.ACCOUNT_LOCKED);
			throw new ApiException(ErrorCode.ACCOUNT_LOCKED);
		}
		if (user.getStatus() != UserStatus.ACTIVE) {
			loginAttemptService.failure(user.getId(), user.getEmail(), LoginMethod.GOOGLE, LoginAttemptService.ACCOUNT_INACTIVE);
			throw new ApiException(ErrorCode.ACCOUNT_INACTIVE);
		}
	}

	private static String firstNameOf(GoogleIdentity identity) {
		String given = blankToNull(identity.givenName());
		return given != null ? given : identity.email().split("@", 2)[0];
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
