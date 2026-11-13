package com.miniGaj.com.iam.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.PhoneAuthProperties;
import com.miniGaj.com.iam.dto.AuthTokensResponse;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.OtpVerifyRequest;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.PhoneLoginResponse;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.PhoneRegisterRequest;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.PhoneVerifyRequest;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.OtpChallenge;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.LoginMethod;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.OtpChallengeRepository;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PhoneNumbers;
import com.miniGaj.com.iam.security.SecureTokens;

import lombok.RequiredArgsConstructor;

/**
 * Mobile-first sign-in (the original app's generate-otp / verify-otp /
 * complete-signup flow), rebuilt on IAM:
 * <pre>
 *   POST /otp/send     {phone}            -> challengeId (code by SMS)
 *   POST /otp/verify   {challengeId,code} -> LOGGED_IN + tokens            (known customer)
 *                                         -> SIGNUP_REQUIRED + signupToken (new number)
 *   POST /otp/register {signupToken,...}  -> new customer + tokens
 * </pre>
 * Nothing reveals whether a number has an account until the caller has proven
 * they hold that phone.
 */
@Service
@RequiredArgsConstructor
public class PhoneAuthService {

	private final OtpService otpService;
	private final OtpChallengeRepository challengeRepository;
	private final AppUserRepository userRepository;
	private final AuthService authService;
	private final PasswordService passwordService;
	private final EmailVerificationService emailVerificationService;
	private final AuditService auditService;
	private final PhoneAuthProperties properties;
	private final Clock clock;

	// ------------------------------------------------------------------
	// Sign in / sign up
	// ------------------------------------------------------------------

	public OtpService.SentChallenge sendLoginOtp(String rawPhone) {
		return otpService.send(normalize(rawPhone), OtpChallenge.Purpose.LOGIN, null);
	}

	@Transactional(noRollbackFor = ApiException.class)
	public PhoneLoginResponse verifyLoginOtp(OtpVerifyRequest request) {
		OtpChallenge challenge = otpService.verify(request.challengeId(), request.code(), OtpChallenge.Purpose.LOGIN, null);
		Instant now = clock.instant();
		String phone = challenge.getPhone();

		AppUser user = userRepository.findByPhoneAndPhoneVerifiedAtIsNotNullAndDeletedAtIsNull(phone)
				.orElseGet(() -> claimPreRegistered(phone, now));
		if (user == null) {
			// Proven phone without an account: hand out a short-lived, single-use sign-up token.
			String signupToken = SecureTokens.newToken();
			challenge.setSignupTokenHash(SecureTokens.hash(signupToken));
			challenge.setSignupExpiresAt(now.plus(properties.signupTokenTtl()));
			return new PhoneLoginResponse(PhoneLoginResponse.SIGNUP_REQUIRED, null, signupToken,
					properties.signupTokenTtl().toSeconds(), PhoneNumbers.mask(phone));
		}

		challenge.setConsumedAt(now);
		if (user.getUserType() != UserType.CUSTOMER) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "Employees sign in with email and password");
		}
		authService.ensureCanSignIn(user, phone, LoginMethod.OTP);
		user.setFailedLoginAttempts(0);
		AuthTokensResponse tokens = authService.completeLogin(user, LoginMethod.OTP, request.deviceId(),
				request.deviceName());
		return new PhoneLoginResponse(PhoneLoginResponse.LOGGED_IN, tokens, null, null, PhoneNumbers.mask(phone));
	}

	/**
	 * An account an agent created for this number (offline onboarding: no password,
	 * no verified email, unverified phone) belongs to whoever proves the phone. The
	 * first OTP sign-in verifies the phone and signs them into that account instead
	 * of creating a duplicate. Ambiguous matches are never claimed.
	 */
	private AppUser claimPreRegistered(String phone, Instant now) {
		List<AppUser> candidates = userRepository.findByPhoneAndPhoneVerifiedAtIsNullAndDeletedAtIsNull(phone).stream()
				.filter(u -> u.getUserType() == UserType.CUSTOMER && u.getStatus() == UserStatus.ACTIVE)
				.filter(u -> u.getPasswordHash() == null && !u.isEmailVerified())
				.toList();
		if (candidates.size() != 1) {
			return null;
		}
		AppUser user = candidates.get(0);
		user.setPhoneVerifiedAt(now);
		auditService.record(user.getId(), AuditAction.PHONE_VERIFIED, "USER", user.getId(), null,
				Map.of("phone", PhoneNumbers.mask(phone), "via", "FIRST_OTP_SIGN_IN"));
		return user;
	}

	/** Creates the customer for a phone proven by {@link #verifyLoginOtp} and signs them in. */
	@Transactional(noRollbackFor = ApiException.class)
	public AuthTokensResponse register(PhoneRegisterRequest request) {
		Instant now = clock.instant();
		OtpChallenge challenge = challengeRepository.findBySignupTokenForUpdate(SecureTokens.hash(request.signupToken()))
				.filter(c -> c.getConsumedAt() == null)
				.filter(c -> c.getSignupExpiresAt() != null && c.getSignupExpiresAt().isAfter(now))
				.orElseThrow(() -> new ApiException(ErrorCode.SIGNUP_TOKEN_INVALID));
		String phone = challenge.getPhone();
		if (userRepository.findByPhoneAndPhoneVerifiedAtIsNotNullAndDeletedAtIsNull(phone).isPresent()) {
			challenge.setConsumedAt(now);
			throw new ApiException(ErrorCode.PHONE_IN_USE);
		}
		String email = request.email() == null || request.email().isBlank() ? null
				: request.email().trim().toLowerCase();
		if (email != null && userRepository.existsByEmailIgnoreCase(email)) {
			throw new ApiException(ErrorCode.DUPLICATE_EMAIL);
		}
		String referralCode = authService.validateReferralCode(request.referralCode());
		boolean withPassword = request.password() != null && !request.password().isEmpty();

		AppUser user = new AppUser();
		user.setFirstName(request.firstName().trim());
		user.setLastName(request.lastName() == null || request.lastName().isBlank() ? null : request.lastName().trim());
		user.setEmail(email);
		user.setPhone(phone);
		user.setPhoneVerifiedAt(challenge.getVerifiedAt());
		user = authService.createCustomer(user, "PHONE_SIGNUP");
		challenge.setConsumedAt(now);

		if (withPassword) {
			passwordService.setInitialPassword(user, request.password());
		}
		authService.publishRegistered(user, request.channel(), null, request.acceptTerms(), request.marketingOptIn(),
				referralCode);
		if (email != null) {
			emailVerificationService.sendVerification(user);
		}
		return authService.completeLogin(user, LoginMethod.OTP, request.deviceId(), request.deviceName());
	}

	// ------------------------------------------------------------------
	// Adding / changing the phone of a signed-in user
	// ------------------------------------------------------------------

	@Transactional
	public OtpService.SentChallenge sendPhoneVerification(AuthenticatedUser caller, String rawPhone) {
		AppUser user = userRepository.findById(caller.userId())
				.orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
		return otpService.send(normalize(rawPhone), OtpChallenge.Purpose.VERIFY_PHONE, user);
	}

	/** The phone becomes verified (a login id) for the caller once the code matches. */
	@Transactional(noRollbackFor = ApiException.class)
	public void verifyPhone(AuthenticatedUser caller, PhoneVerifyRequest request) {
		OtpChallenge challenge = otpService.verify(request.challengeId(), request.code(),
				OtpChallenge.Purpose.VERIFY_PHONE, caller.userId());
		Instant now = clock.instant();
		challenge.setConsumedAt(now);
		AppUser user = userRepository.findById(caller.userId())
				.orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
		String phone = challenge.getPhone();
		userRepository.findByPhoneAndPhoneVerifiedAtIsNotNullAndDeletedAtIsNull(phone)
				.filter(other -> !other.getId().equals(user.getId()))
				.ifPresent(other -> {
					throw new ApiException(ErrorCode.PHONE_IN_USE);
				});
		String previous = user.getPhone();
		user.setPhone(phone);
		user.setPhoneVerifiedAt(now);
		// A concurrent claim of the same phone is still stopped by uk_users_verified_phone at commit.
		auditService.record(user.getId(), AuditAction.PHONE_VERIFIED, "USER", user.getId(),
				previous == null ? null : Map.of("phone", PhoneNumbers.mask(previous)),
				Map.of("phone", PhoneNumbers.mask(phone)));
	}

	private String normalize(String rawPhone) {
		return PhoneNumbers.normalize(rawPhone, properties.defaultCountryCode())
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Invalid phone number",
						List.of(Map.of("field", "phone", "message", "is not a valid mobile number"))));
	}
}
