package com.miniGaj.com.iam.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.config.PhoneAuthProperties;
import com.miniGaj.com.iam.dto.AuthTokensResponse;
import com.miniGaj.com.iam.dto.ChangePasswordRequest;
import com.miniGaj.com.iam.dto.CustomerRegisterRequest;
import com.miniGaj.com.iam.dto.LoginRequest;
import com.miniGaj.com.iam.dto.MeResponse;
import com.miniGaj.com.iam.dto.SessionResponse;
import com.miniGaj.com.iam.dto.UpdateProfileRequest;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.Role;
import com.miniGaj.com.iam.entity.UserRole;
import com.miniGaj.com.iam.entity.UserSession;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.LoginMethod;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.SignupChannel;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.event.CustomerRegistered;
import com.miniGaj.com.iam.event.ReferralCodeValidator;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.RoleRepository;
import com.miniGaj.com.iam.repository.TrustedDeviceRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;
import com.miniGaj.com.iam.repository.UserSessionRepository;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.EffectivePermissions;
import com.miniGaj.com.iam.security.JwtService;
import com.miniGaj.com.iam.security.PermissionResolver;
import com.miniGaj.com.iam.security.PhoneNumbers;
import com.miniGaj.com.iam.security.SystemRoles;

import lombok.RequiredArgsConstructor;

/**
 * Authentication use cases. Methods that must persist security state even when
 * they fail (failed-login counters, lockouts, token-reuse revocation) use
 * {@code noRollbackFor = ApiException.class}.
 */
@Service
@RequiredArgsConstructor
public class AuthService {

	private static final String TOKEN_TYPE = "Bearer";

	private final AppUserRepository userRepository;
	private final RoleRepository roleRepository;
	private final UserRoleRepository userRoleRepository;
	private final UserSessionRepository sessionRepository;
	private final PasswordService passwordService;
	private final EmailVerificationService emailVerificationService;
	private final SessionService sessionService;
	private final LoginAttemptService loginAttemptService;
	private final PermissionResolver permissionResolver;
	private final JwtService jwtService;
	private final AuditService auditService;
	private final IamProperties properties;
	private final PhoneAuthProperties phoneProperties;
	private final TrustedDeviceRepository trustedDeviceRepository;
	private final ApplicationEventPublisher events;
	private final ObjectProvider<ReferralCodeValidator> referralCodeValidator;
	private final Clock clock;

	// ------------------------------------------------------------------
	// Registration
	// ------------------------------------------------------------------

	/** Public sign-up. Always creates a CUSTOMER with only the CUSTOMER role. */
	@Transactional
	public void registerCustomer(CustomerRegisterRequest request) {
		String email = normalizeEmail(request.email());
		if (userRepository.existsByEmailIgnoreCase(email)) {
			throw new ApiException(ErrorCode.DUPLICATE_EMAIL);
		}
		String referralCode = validateReferralCode(request.referralCode());

		AppUser user = new AppUser();
		user.setFirstName(request.firstName().trim());
		user.setLastName(trimToNull(request.lastName()));
		user.setEmail(email);
		// Contact number only: it becomes a login id once proven with an OTP.
		user.setPhone(normalizePhoneOrNull(request.phone()));
		user = createCustomer(user, "SELF_REGISTRATION");

		passwordService.setInitialPassword(user, request.password());
		publishRegistered(user, request.channel(), null, request.acceptTerms(), request.marketingOptIn(), referralCode);
		emailVerificationService.sendVerification(user);
	}

	/**
	 * Checks an optional referral / agent code before any account is created.
	 *
	 * @return the trimmed code, or null when none was given
	 */
	public String validateReferralCode(String code) {
		if (code == null || code.isBlank()) {
			return null;
		}
		String trimmed = code.trim().toUpperCase(Locale.ROOT);
		referralCodeValidator.ifAvailable(validator -> validator.validate(trimmed));
		return trimmed;
	}

	/**
	 * Saves a new CUSTOMER (fields already set by the caller) with only the CUSTOMER
	 * role, and audits it. Shared by every sign-up path.
	 */
	@Transactional
	public AppUser createCustomer(AppUser user, String source) {
		Role customerRole = roleRepository.findByName(SystemRoles.CUSTOMER)
				.orElseThrow(() -> new IllegalStateException("CUSTOMER role missing - did the migrations run?"));
		user.setUserType(UserType.CUSTOMER);
		user.setStatus(UserStatus.ACTIVE);
		try {
			user = userRepository.saveAndFlush(user);
		} catch (DataIntegrityViolationException e) {
			// Concurrent registration with the same email / verified phone won the race.
			throw new ApiException(user.getEmail() != null ? ErrorCode.DUPLICATE_EMAIL : ErrorCode.PHONE_IN_USE);
		}
		userRoleRepository.save(new UserRole(user, customerRole, null));
		Map<String, Object> details = new java.util.LinkedHashMap<>();
		details.put("userType", UserType.CUSTOMER);
		details.put("roles", List.of(SystemRoles.CUSTOMER));
		details.put("source", source);
		if (user.getEmail() != null) {
			details.put("email", user.getEmail());
		}
		if (user.isPhoneVerified()) {
			details.put("phone", PhoneNumbers.mask(user.getPhone()));
		}
		auditService.record(user.getId(), AuditAction.USER_CREATED, "USER", user.getId(), null, details);
		return user;
	}

	/** Lets other modules set up what belongs to a new customer (profile, consents, referral...). */
	public void publishRegistered(AppUser user, SignupChannel channel, Long onboardedByUserId, Boolean acceptedTerms,
			Boolean marketingOptIn, String referralCode) {
		events.publishEvent(new CustomerRegistered(user.getId(), channel == null ? SignupChannel.WEB : channel,
				onboardedByUserId, Boolean.TRUE.equals(acceptedTerms), Boolean.TRUE.equals(marketingOptIn), referralCode,
				ClientInfo.current().ipAddress()));
	}

	// ------------------------------------------------------------------
	// Login / refresh
	// ------------------------------------------------------------------

	/**
	 * Password login for one user type (customer and back-office logins are separate
	 * endpoints). Account state is revealed only after the password is verified, so
	 * the response cannot be used to probe which emails exist - except for a
	 * temporary brute-force lock, which must be checked first.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public AuthTokensResponse login(LoginRequest request, UserType expectedType) {
		Instant now = clock.instant();
		String email = normalizeEmail(request.email());

		Optional<AppUser> candidate = userRepository.findByEmailIgnoreCase(email)
				.filter(u -> u.getStatus() != UserStatus.DELETED && u.getUserType() == expectedType);
		if (candidate.isEmpty()) {
			passwordService.burnTime(request.password());
			loginAttemptService.failure(null, email, LoginMethod.PASSWORD, LoginAttemptService.UNKNOWN_ACCOUNT);
			throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
		}
		AppUser user = candidate.get();

		if (user.isTemporarilyLocked(now)) {
			loginAttemptService.failure(user.getId(), email, LoginMethod.PASSWORD, LoginAttemptService.TEMPORARILY_LOCKED);
			throw new ApiException(ErrorCode.ACCOUNT_LOCKED, "Too many failed login attempts. Try again later.");
		}

		if (!passwordService.matches(request.password(), user.getPasswordHash())) {
			registerFailedPassword(user, now);
			loginAttemptService.failure(user.getId(), email, LoginMethod.PASSWORD, LoginAttemptService.BAD_PASSWORD);
			throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
		}

		ensureCanSignIn(user, email);

		user.setFailedLoginAttempts(0);
		user.setLockedUntil(null);
		passwordService.upgradeIfNeeded(user, request.password());
		return completeLogin(user, LoginMethod.PASSWORD, request.deviceId(), request.deviceName());
	}

	/**
	 * Final step of every successful sign-in (password or Google), after the caller
	 * has verified the credentials and that the account may sign in: opens a
	 * session, records the attempt and issues tokens.
	 */
	@Transactional
	public AuthTokensResponse completeLogin(AppUser user, LoginMethod method, String deviceId, String deviceName) {
		user.setLastLoginAt(clock.instant());
		SessionService.IssuedSession issued = sessionService.create(user, method, trimToNull(deviceId),
				trimToNull(deviceName));
		loginAttemptService.success(user.getId(), user.getEmail(), method);
		auditService.record(user.getId(), AuditAction.LOGIN_SUCCESS, "SESSION", issued.session().getId(), null,
				Map.of("loginMethod", method, "userType", user.getUserType()));
		return tokens(user, issued.session(), issued.refreshToken());
	}

	/** Exchanges a refresh token for a new access + refresh token pair (rotation). */
	@Transactional(noRollbackFor = ApiException.class)
	public AuthTokensResponse refresh(String refreshToken) {
		UserSession session = sessionService.findForRefresh(refreshToken);
		AppUser user = session.getUser();
		if (user.getStatus() == UserStatus.LOCKED) {
			throw new ApiException(ErrorCode.ACCOUNT_LOCKED);
		}
		if (user.getStatus() != UserStatus.ACTIVE) {
			throw new ApiException(ErrorCode.ACCOUNT_INACTIVE);
		}
		String newRefreshToken = sessionService.rotate(session);
		return tokens(user, session, newRefreshToken);
	}

	// ------------------------------------------------------------------
	// Logout / sessions
	// ------------------------------------------------------------------

	@Transactional
	public void logout(AuthenticatedUser caller) {
		sessionRepository.findById(caller.sessionId()).ifPresent(session -> {
			sessionService.revoke(session, SessionService.REASON_LOGOUT);
			auditService.record(caller.userId(), AuditAction.LOGOUT, "SESSION", session.getId(), null, null);
		});
	}

	/** Revokes every session and invalidates all outstanding access tokens immediately. */
	@Transactional
	public void logoutAll(AuthenticatedUser caller) {
		AppUser user = loadUser(caller.userId());
		int revoked = sessionService.revokeAll(user.getId(), SessionService.REASON_LOGOUT_ALL, null);
		user.setTokenVersion(user.getTokenVersion() + 1);
		// "Everywhere" includes PIN sign-in from trusted devices.
		Instant now = clock.instant();
		int devices = 0;
		for (var device : trustedDeviceRepository.findByUser_IdAndRevokedAtIsNullOrderByCreatedAtDesc(user.getId())) {
			device.setRevokedAt(now);
			device.setRevokeReason(SessionService.REASON_LOGOUT_ALL);
			devices++;
		}
		auditService.record(user.getId(), AuditAction.LOGOUT_ALL, "USER", user.getId(), null,
				Map.of("sessionsRevoked", revoked, "devicesRevoked", devices));
	}

	@Transactional(readOnly = true)
	public List<SessionResponse> sessions(AuthenticatedUser caller) {
		return sessionService.activeSessions(caller.userId()).stream()
				.map(s -> new SessionResponse(s.getId(), s.getDeviceName(),
						UserAgentParser.browser(s.getUserAgent()), UserAgentParser.operatingSystem(s.getUserAgent()),
						s.getIpAddress(), s.getLoginMethod(), s.getCreatedAt(), s.getLastUsedAt(), s.getExpiresAt(),
						s.getId().equals(caller.sessionId())))
				.toList();
	}

	/** Revokes one of the caller's own sessions. Other users' sessions look like "not found". */
	@Transactional
	public void revokeSession(AuthenticatedUser caller, UUID sessionId) {
		UserSession session = sessionRepository.findById(sessionId)
				.filter(s -> s.getUser().getId().equals(caller.userId()))
				.filter(s -> s.isActive(clock.instant()))
				.orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND));
		sessionService.revoke(session, SessionService.REASON_USER_REVOKED);
		auditService.record(caller.userId(), AuditAction.SESSION_REVOKED, "SESSION", sessionId, null,
				Map.of("revokeReason", SessionService.REASON_USER_REVOKED));
	}

	// ------------------------------------------------------------------
	// Password / profile
	// ------------------------------------------------------------------

	@Transactional
	public void changePassword(AuthenticatedUser caller, ChangePasswordRequest request) {
		AppUser user = loadUser(caller.userId());
		if (!passwordService.matches(request.currentPassword(), user.getPasswordHash())) {
			throw new ApiException(ErrorCode.CURRENT_PASSWORD_INCORRECT);
		}
		passwordService.changePassword(user, request.newPassword());

		int revoked = request.shouldRevokeOtherSessions()
				? sessionService.revokeAll(user.getId(), SessionService.REASON_PASSWORD_CHANGED, caller.sessionId())
				: 0;
		auditService.record(user.getId(), AuditAction.PASSWORD_CHANGED, "USER", user.getId(), null,
				Map.of("otherSessionsRevoked", revoked));
	}

	@Transactional
	public MeResponse updateProfile(AuthenticatedUser caller, UpdateProfileRequest request) {
		AppUser user = loadUser(caller.userId());
		Map<String, Object> before = profileValues(user);
		user.setFirstName(request.firstName().trim());
		user.setLastName(trimToNull(request.lastName()));
		String phone = normalizePhoneOrNull(request.phone());
		if (user.isPhoneVerified() && phone == null) {
			phone = user.getPhone(); // leaving the field out keeps the verified sign-in number
		}
		if (user.isPhoneVerified() && !java.util.Objects.equals(phone, user.getPhone())) {
			// A verified phone is a login id: it only changes through OTP verification.
			throw new ApiException(ErrorCode.CONFLICT, "Your phone is verified; change it with phone verification");
		}
		user.setPhone(phone);
		Map<String, Object> after = profileValues(user);
		if (!before.equals(after)) {
			auditService.record(user.getId(), AuditAction.USER_UPDATED, "USER", user.getId(), before, after);
		}
		return me(caller);
	}

	private static Map<String, Object> profileValues(AppUser user) {
		Map<String, Object> values = new java.util.LinkedHashMap<>();
		values.put("firstName", user.getFirstName());
		values.put("lastName", String.valueOf(user.getLastName()));
		values.put("phone", String.valueOf(user.getPhone()));
		return values;
	}

	@Transactional(readOnly = true)
	public MeResponse me(AuthenticatedUser caller) {
		AppUser user = loadUser(caller.userId());
		EffectivePermissions access = permissionResolver.resolve(user.getId());
		Map<String, PermissionScope> narrowScopes = access.granted().entrySet().stream()
				.filter(e -> e.getValue() != PermissionScope.ALL)
				.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, TreeMap::new));
		return new MeResponse(user.getId(), user.getFirstName(), user.getLastName(), user.getEmail(), user.getPhone(),
				user.getUserType(), user.getStatus(), user.isEmailVerified(), user.isPhoneVerified(),
				user.isForcePasswordChange(),
				user.getLastLoginAt(), access.roles(), access.granted().keySet(), narrowScopes);
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private void registerFailedPassword(AppUser user, Instant now) {
		IamProperties.Lockout lockout = properties.lockout();
		int failures = user.getFailedLoginAttempts() + 1;
		auditService.record(user.getId(), AuditAction.LOGIN_FAILED, "USER", user.getId(), null,
				Map.of("reason", LoginAttemptService.BAD_PASSWORD, "consecutiveFailures", failures));
		if (failures >= lockout.maxFailedAttempts()) {
			Instant until = now.plus(lockout.lockDuration());
			user.setLockedUntil(until);
			user.setFailedLoginAttempts(0);
			auditService.record(null, AuditAction.USER_LOCKED, "USER", user.getId(), null,
					Map.of("reason", "TOO_MANY_FAILED_LOGINS", "lockedUntil", until.toString()));
		} else {
			user.setFailedLoginAttempts(failures);
		}
	}

	/**
	 * Account-state gate for sign-ins that prove the person some other way than a
	 * password + verified email (OTP to a verified phone, trusted-device PIN).
	 *
	 * @param identifier what the user signed in with (phone / device), for the login-attempt log
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public void ensureCanSignIn(AppUser user, String identifier, LoginMethod method) {
		if (user.isTemporarilyLocked(clock.instant())) {
			loginAttemptService.failure(user.getId(), identifier, method, LoginAttemptService.TEMPORARILY_LOCKED);
			throw new ApiException(ErrorCode.ACCOUNT_LOCKED, "Too many failed login attempts. Try again later.");
		}
		switch (user.getStatus()) {
			case ACTIVE -> {
			}
			case LOCKED -> {
				loginAttemptService.failure(user.getId(), identifier, method, LoginAttemptService.ACCOUNT_LOCKED);
				throw new ApiException(ErrorCode.ACCOUNT_LOCKED);
			}
			default -> {
				loginAttemptService.failure(user.getId(), identifier, method, LoginAttemptService.ACCOUNT_INACTIVE);
				throw new ApiException(ErrorCode.ACCOUNT_INACTIVE);
			}
		}
	}

	private void ensureCanSignIn(AppUser user, String email) {
		switch (user.getStatus()) {
			case ACTIVE -> {
			}
			case LOCKED -> {
				loginAttemptService.failure(user.getId(), email, LoginMethod.PASSWORD, LoginAttemptService.ACCOUNT_LOCKED);
				throw new ApiException(ErrorCode.ACCOUNT_LOCKED);
			}
			default -> {
				loginAttemptService.failure(user.getId(), email, LoginMethod.PASSWORD, LoginAttemptService.ACCOUNT_INACTIVE);
				throw new ApiException(ErrorCode.ACCOUNT_INACTIVE);
			}
		}
		if (properties.login().requireEmailVerification() && !user.isEmailVerified()) {
			loginAttemptService.failure(user.getId(), email, LoginMethod.PASSWORD, LoginAttemptService.EMAIL_NOT_VERIFIED);
			throw new ApiException(ErrorCode.EMAIL_NOT_VERIFIED);
		}
	}

	private AuthTokensResponse tokens(AppUser user, UserSession session, String refreshToken) {
		EffectivePermissions access = permissionResolver.resolve(user.getId());
		AuthTokensResponse.UserSummary summary = new AuthTokensResponse.UserSummary(user.getId(), user.getFullName(),
				user.getEmail(), user.getUserType(), access.roles(), access.granted().keySet(),
				user.isForcePasswordChange());
		return new AuthTokensResponse(jwtService.issueAccessToken(user, session.getId()), refreshToken, TOKEN_TYPE,
				jwtService.accessTokenTtlSeconds(), session.getId(), summary);
	}

	private AppUser loadUser(Long userId) {
		return userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
	}

	private static String normalizeEmail(String email) {
		return email.trim().toLowerCase();
	}

	private String normalizePhoneOrNull(String phone) {
		if (phone == null || phone.isBlank()) {
			return null;
		}
		return PhoneNumbers.normalize(phone, phoneProperties.defaultCountryCode())
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Invalid phone number",
						List.of(Map.of("field", "phone", "message", "is not a valid phone number"))));
	}

	private static String trimToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
