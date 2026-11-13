package com.miniGaj.com.iam.dto;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.miniGaj.com.iam.enums.SignupChannel;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Requests and responses of phone OTP sign-in and trusted-device PINs. */
public final class PhoneAuthDtos {

	private PhoneAuthDtos() {
	}

	public record OtpSendRequest(
			@Schema(example = "9876543210", description = "Mobile number; +91 is assumed when no country code is given")
			@NotBlank @Size(max = 20) String phone) {
	}

	public record OtpVerifyRequest(
			@NotNull UUID challengeId,
			@Schema(example = "123456") @NotBlank @Pattern(regexp = "^[0-9]{4,8}$", message = "must be the digits you received") String code,
			@Schema(description = "Stable client-generated device identifier (optional)") @Size(max = 128) String deviceId,
			@Size(max = 255) String deviceName) {
	}

	/** Outcome of a verified login OTP: signed in, or the number is new and needs sign-up. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record PhoneLoginResponse(
			@Schema(description = "LOGGED_IN or SIGNUP_REQUIRED") String status,
			AuthTokensResponse tokens,
			@Schema(description = "SIGNUP_REQUIRED only: pass to /otp/register") String signupToken,
			Long signupExpiresInSeconds,
			String maskedPhone) {

		public static final String LOGGED_IN = "LOGGED_IN";
		public static final String SIGNUP_REQUIRED = "SIGNUP_REQUIRED";
	}

	public record PhoneRegisterRequest(
			@NotBlank @Size(max = 128) String signupToken,
			@Schema(example = "Ravi") @NotBlank @Size(max = 100) String firstName,
			@Schema(example = "Kumar") @Size(max = 100) String lastName,
			@Schema(description = "Optional; a verification link is sent") @Email @Size(max = 254) String email,
			@Schema(description = "Optional; enables email + password login once the email is verified") @Size(max = 128) String password,
			@NotNull @AssertTrue(message = "must be accepted") Boolean acceptTerms,
			Boolean marketingOptIn,
			@Schema(description = "WEB (default) or APP") SignupChannel channel,
			@Schema(description = "Optional referral code of a friend, or an agent code") @Size(max = 20) String referralCode,
			@Size(max = 128) String deviceId,
			@Size(max = 255) String deviceName) {
	}

	public record PhoneVerifyRequest(
			@NotNull UUID challengeId,
			@NotBlank @Pattern(regexp = "^[0-9]{4,8}$", message = "must be the digits you received") String code) {
	}

	public record DeviceRegisterRequest(
			@Schema(example = "Ravi's Pixel 8") @Size(max = 100) String deviceName,
			@Schema(example = "482916", description = "4-6 digits") @NotBlank @Size(max = 6) String pin) {
	}

	/** Returned once: the app stores deviceId + deviceSecret in secure storage (Keystore / Keychain). */
	public record DeviceRegisteredResponse(UUID deviceId, String deviceSecret, String deviceName) {
	}

	public record DeviceResponse(UUID id, String deviceName, Instant createdAt, Instant lastUsedAt) {
	}

	public record PinLoginRequest(
			@NotNull UUID deviceId,
			@NotBlank @Size(max = 128) String deviceSecret,
			@NotBlank @Size(max = 6) String pin) {
	}
}
