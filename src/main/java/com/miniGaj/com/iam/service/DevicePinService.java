package com.miniGaj.com.iam.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.PhoneAuthProperties;
import com.miniGaj.com.iam.dto.AuthTokensResponse;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.DeviceRegisteredResponse;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.DeviceResponse;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.PinLoginRequest;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.TrustedDevice;
import com.miniGaj.com.iam.entity.UserSession;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.LoginMethod;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.TrustedDeviceRepository;
import com.miniGaj.com.iam.repository.UserSessionRepository;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PinPolicy;
import com.miniGaj.com.iam.security.SecureTokens;

import lombok.RequiredArgsConstructor;

/**
 * Quick sign-in with a short PIN on a trusted device - the original app's M-PIN,
 * made safe: the PIN is hashed, only works together with a 256-bit secret held by
 * that one device, and a few wrong PINs revoke the device (full login needed).
 * Customers only: employees always sign in with email + password.
 */
@Service
@RequiredArgsConstructor
public class DevicePinService {

	static final String BAD_PIN = "BAD_PIN";
	static final String UNKNOWN_DEVICE = "UNKNOWN_DEVICE";
	static final String REASON_USER_REVOKED = "USER_REVOKED";
	static final String REASON_TOO_MANY_PINS = "TOO_MANY_WRONG_PINS";

	private final TrustedDeviceRepository deviceRepository;
	private final UserSessionRepository sessionRepository;
	private final AppUserRepository userRepository;
	private final AuthService authService;
	private final LoginAttemptService loginAttemptService;
	private final PasswordService passwordService;
	private final PasswordEncoder passwordEncoder;
	private final AuditService auditService;
	private final PhoneAuthProperties properties;
	private final Clock clock;

	/**
	 * Trusts the caller's current device. Needs a recent sign-in, so a stolen
	 * long-lived session cannot quietly add a PIN.
	 *
	 * @return the device id and secret - returned once, never stored in clear
	 */
	@Transactional
	public DeviceRegisteredResponse register(AuthenticatedUser caller, String deviceName, String pin) {
		if (caller.userType() != UserType.CUSTOMER) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "Device PINs are for customer accounts");
		}
		Instant now = clock.instant();
		UserSession session = sessionRepository.findById(caller.sessionId())
				.orElseThrow(() -> new ApiException(ErrorCode.SESSION_REVOKED));
		if (session.getCreatedAt().isBefore(now.minus(properties.freshLoginWindow()))) {
			throw new ApiException(ErrorCode.REAUTHENTICATION_REQUIRED);
		}
		PinPolicy.validate(pin);
		if (deviceRepository.countByUser_IdAndRevokedAtIsNull(caller.userId()) >= properties.maxDevicesPerUser()) {
			throw new ApiException(ErrorCode.LIMIT_REACHED, "Too many trusted devices; remove one first");
		}
		AppUser user = userRepository.getReferenceById(caller.userId());
		String secret = SecureTokens.newToken();
		TrustedDevice device = new TrustedDevice();
		device.setId(UUID.randomUUID());
		device.setUser(user);
		device.setDeviceName(deviceName == null || deviceName.isBlank() ? null : deviceName.trim());
		device.setSecretHash(SecureTokens.hash(secret));
		device.setPinHash(passwordEncoder.encode(pin));
		device.setCreatedAt(now);
		deviceRepository.save(device);
		auditService.record(caller.userId(), AuditAction.DEVICE_REGISTERED, "DEVICE", device.getId(), null,
				device.getDeviceName() == null ? null : Map.of("deviceName", device.getDeviceName()));
		return new DeviceRegisteredResponse(device.getId(), secret, device.getDeviceName());
	}

	@Transactional(readOnly = true)
	public List<DeviceResponse> list(AuthenticatedUser caller) {
		return deviceRepository.findByUser_IdAndRevokedAtIsNullOrderByCreatedAtDesc(caller.userId()).stream()
				.map(d -> new DeviceResponse(d.getId(), d.getDeviceName(), d.getCreatedAt(), d.getLastUsedAt()))
				.toList();
	}

	/** Other users' devices look like "not found". */
	@Transactional
	public void revoke(AuthenticatedUser caller, UUID deviceId) {
		TrustedDevice device = deviceRepository.findById(deviceId)
				.filter(d -> d.getUser().getId().equals(caller.userId()))
				.filter(TrustedDevice::isActive)
				.orElseThrow(() -> new ApiException(ErrorCode.DEVICE_NOT_FOUND));
		device.setRevokedAt(clock.instant());
		device.setRevokeReason(REASON_USER_REVOKED);
		auditService.record(caller.userId(), AuditAction.DEVICE_REVOKED, "DEVICE", deviceId, null,
				Map.of("revokeReason", REASON_USER_REVOKED));
	}

	/**
	 * Device id + device secret + PIN. Every failure looks the same to the client;
	 * wrong PINs are counted (committed even though the request fails).
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public AuthTokensResponse login(PinLoginRequest request) {
		Instant now = clock.instant();
		TrustedDevice device = deviceRepository.findForUpdate(request.deviceId())
				.filter(TrustedDevice::isActive)
				.filter(d -> MessageDigest.isEqual(d.getSecretHash().getBytes(StandardCharsets.UTF_8),
						SecureTokens.hash(request.deviceSecret()).getBytes(StandardCharsets.UTF_8)))
				.orElse(null);
		String identifier = "device:" + request.deviceId();
		if (device == null) {
			passwordService.burnTime(request.pin()); // same cost as a real PIN check
			loginAttemptService.failure(null, identifier, LoginMethod.DEVICE_PIN, UNKNOWN_DEVICE);
			throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "Sign in with your phone number again");
		}
		AppUser user = device.getUser();
		authService.ensureCanSignIn(user, identifier, LoginMethod.DEVICE_PIN);

		if (!passwordEncoder.matches(request.pin(), device.getPinHash())) {
			int failures = device.getFailedAttempts() + 1;
			device.setFailedAttempts(failures);
			loginAttemptService.failure(user.getId(), identifier, LoginMethod.DEVICE_PIN, BAD_PIN);
			if (failures >= properties.pinMaxAttempts()) {
				device.setRevokedAt(now);
				device.setRevokeReason(REASON_TOO_MANY_PINS);
				auditService.record(null, AuditAction.DEVICE_REVOKED, "DEVICE", device.getId(), null,
						Map.of("revokeReason", REASON_TOO_MANY_PINS));
				throw new ApiException(ErrorCode.INVALID_CREDENTIALS,
						"Too many wrong PINs; sign in with your phone number again");
			}
			throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "Wrong PIN",
					Map.of("remainingAttempts", properties.pinMaxAttempts() - failures));
		}

		device.setFailedAttempts(0);
		device.setLastUsedAt(now);
		return authService.completeLogin(user, LoginMethod.DEVICE_PIN, device.getId().toString(), device.getDeviceName());
	}
}
