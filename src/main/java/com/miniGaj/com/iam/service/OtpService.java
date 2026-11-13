package com.miniGaj.com.iam.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.config.PhoneAuthProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.OtpChallenge;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.ratelimit.RateLimitRules;
import com.miniGaj.com.iam.ratelimit.RateLimiter;
import com.miniGaj.com.iam.repository.OtpChallengeRepository;
import com.miniGaj.com.iam.security.PhoneNumbers;
import com.miniGaj.com.iam.sms.SmsDispatcher;
import com.miniGaj.com.iam.sms.SmsMessage;

/**
 * One-time codes sent by SMS. The code is never stored - only
 * HMAC-SHA256(server key, challenge id + code), so a database leak does not
 * reveal live codes and a 6-digit code cannot be brute-forced offline.
 * Each challenge allows a few guesses, expires quickly, and is replaced by
 * any newer code for the same phone and purpose.
 */
@Service
public class OtpService {

	private static final SecureRandom RANDOM = new SecureRandom();

	private final OtpChallengeRepository challengeRepository;
	private final SmsDispatcher smsDispatcher;
	private final RateLimiter rateLimiter;
	private final RateLimitRules rateLimitRules;
	private final PhoneAuthProperties phoneProperties;
	private final Clock clock;
	private final byte[] hmacKey;

	public OtpService(OtpChallengeRepository challengeRepository, SmsDispatcher smsDispatcher, RateLimiter rateLimiter,
			RateLimitRules rateLimitRules, PhoneAuthProperties phoneProperties, IamProperties iamProperties,
			Clock clock) {
		this.challengeRepository = challengeRepository;
		this.smsDispatcher = smsDispatcher;
		this.rateLimiter = rateLimiter;
		this.rateLimitRules = rateLimitRules;
		this.phoneProperties = phoneProperties;
		this.clock = clock;
		// Separate key per purpose: derived from the JWT secret, never used to sign anything else.
		this.hmacKey = hmac(iamProperties.jwt().secret().getBytes(StandardCharsets.UTF_8), "otp-hmac-v1");
	}

	/** What the client needs to show "code sent" and to verify it. */
	public record SentChallenge(UUID challengeId, String maskedPhone, long expiresInSeconds) {
	}

	/**
	 * Sends a fresh code, retiring earlier open codes for the same phone and purpose.
	 *
	 * @param phone E.164
	 * @param user  the signed-in user for VERIFY_PHONE, null for LOGIN
	 */
	@Transactional
	public SentChallenge send(String phone, OtpChallenge.Purpose purpose, AppUser user) {
		if (!phoneProperties.smsEnabled()) {
			throw new ApiException(ErrorCode.FEATURE_UNAVAILABLE, "Phone sign-in is not configured");
		}
		throttle(RateLimitRules.OTP_RESEND_PER_PHONE, phone);
		throttle(RateLimitRules.OTP_SEND_PER_PHONE, phone);

		Instant now = clock.instant();
		challengeRepository.findByPhoneAndPurposeAndConsumedAtIsNull(phone, purpose)
				.forEach(open -> open.setConsumedAt(now));

		String code = newCode(phoneProperties.otpLength());
		OtpChallenge challenge = new OtpChallenge();
		challenge.setId(UUID.randomUUID());
		challenge.setPhone(phone);
		challenge.setPurpose(purpose);
		challenge.setUser(user);
		challenge.setCodeHash(codeHash(challenge.getId(), code));
		challenge.setExpiresAt(now.plus(phoneProperties.otpTtl()));
		challenge.setIpAddress(ClientInfo.current().ipAddress());
		challenge.setCreatedAt(now);
		challengeRepository.save(challenge);

		long minutes = Math.max(1, phoneProperties.otpTtl().toMinutes());
		SmsMessage.Kind kind = purpose == OtpChallenge.Purpose.LOGIN ? SmsMessage.Kind.LOGIN_OTP
				: SmsMessage.Kind.VERIFY_PHONE_OTP;
		smsDispatcher.queue(new SmsMessage(kind, phone,
				code + " is your MiniGaj verification code. It expires in " + minutes
						+ " minutes. Do not share it with anyone.", code));
		return new SentChallenge(challenge.getId(), PhoneNumbers.mask(phone), phoneProperties.otpTtl().toSeconds());
	}

	/**
	 * Checks a code. Wrong guesses are counted even though the request fails; after
	 * the last allowed guess the challenge is discarded.
	 *
	 * @param userId for VERIFY_PHONE, the signed-in user who must own the challenge
	 * @return the verified challenge (locked for the rest of the transaction)
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public OtpChallenge verify(UUID challengeId, String code, OtpChallenge.Purpose purpose, Long userId) {
		Instant now = clock.instant();
		OtpChallenge challenge = challengeId == null ? null : challengeRepository.findForUpdate(challengeId)
				.filter(c -> c.getPurpose() == purpose)
				.filter(c -> userId == null || (c.getUser() != null && userId.equals(c.getUser().getId())))
				.orElse(null);
		if (challenge == null || !challenge.isOpen(now)) {
			if (challenge != null && challenge.getConsumedAt() == null && challenge.getVerifiedAt() == null) {
				challenge.setConsumedAt(now); // expired
			}
			throw new ApiException(ErrorCode.OTP_EXPIRED);
		}
		if (code == null || !MessageDigest.isEqual(codeHash(challenge.getId(), code.trim()).getBytes(StandardCharsets.UTF_8),
				challenge.getCodeHash().getBytes(StandardCharsets.UTF_8))) {
			int attempts = challenge.getAttempts() + 1;
			challenge.setAttempts(attempts);
			int remaining = Math.max(0, phoneProperties.otpMaxAttempts() - attempts);
			if (remaining == 0) {
				challenge.setConsumedAt(now);
				throw new ApiException(ErrorCode.OTP_EXPIRED, "Too many wrong codes; request a new one");
			}
			throw new ApiException(ErrorCode.OTP_INVALID, ErrorCode.OTP_INVALID.getDefaultMessage(),
					Map.of("remainingAttempts", remaining));
		}
		challenge.setVerifiedAt(now);
		return challenge;
	}

	private void throttle(String rule, String phone) {
		if (!rateLimitRules.enabled()) {
			return;
		}
		RateLimiter.Decision decision = rateLimiter.tryAcquire(rule + ":phone:" + phone, rateLimitRules.get(rule));
		if (!decision.allowed()) {
			throw new ApiException(ErrorCode.RATE_LIMITED, "Please wait before requesting another code",
					Map.of("retryAfterSeconds", Math.max(1, decision.retryAfter().toSeconds())));
		}
	}

	private String codeHash(UUID challengeId, String code) {
		return HexFormat.of().formatHex(hmac(hmacKey, challengeId + ":" + code));
	}

	private static String newCode(int length) {
		StringBuilder code = new StringBuilder(length);
		for (int i = 0; i < length; i++) {
			code.append(RANDOM.nextInt(10));
		}
		return code.toString();
	}

	private static byte[] hmac(byte[] key, String data) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(key, "HmacSHA256"));
			return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("HmacSHA256 not available", e);
		}
	}
}
