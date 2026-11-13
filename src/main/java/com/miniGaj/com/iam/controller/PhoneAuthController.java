package com.miniGaj.com.iam.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.dto.AuthTokensResponse;
import com.miniGaj.com.iam.dto.MeResponse;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.DeviceRegisterRequest;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.DeviceRegisteredResponse;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.DeviceResponse;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.OtpSendRequest;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.OtpVerifyRequest;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.PhoneLoginResponse;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.PhoneRegisterRequest;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.PhoneVerifyRequest;
import com.miniGaj.com.iam.dto.PhoneAuthDtos.PinLoginRequest;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RefreshTokenCookies;
import com.miniGaj.com.iam.security.RequirePermission;
import com.miniGaj.com.iam.service.AuthService;
import com.miniGaj.com.iam.service.DevicePinService;
import com.miniGaj.com.iam.service.OtpService;
import com.miniGaj.com.iam.service.PhoneAuthService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(AuthController.BASE_PATH)
@RequiredArgsConstructor
@Tag(name = "Phone sign-in", description = "Mobile OTP sign-up / login, phone verification and trusted-device PINs")
public class PhoneAuthController {

	public static final String OTP_SEND = AuthController.BASE_PATH + "/otp/send";
	public static final String OTP_VERIFY = AuthController.BASE_PATH + "/otp/verify";
	public static final String OTP_REGISTER = AuthController.BASE_PATH + "/otp/register";
	public static final String PIN_LOGIN = AuthController.BASE_PATH + "/pin-login";

	/** Endpoints reachable without an access token. */
	public static final List<String> PUBLIC_PATHS = List.of(OTP_SEND, OTP_VERIFY, OTP_REGISTER, PIN_LOGIN);

	private final PhoneAuthService phoneAuthService;
	private final DevicePinService devicePinService;
	private final AuthService authService;
	private final RefreshTokenCookies refreshCookies;

	// --- Public ----------------------------------------------------------

	@Operation(summary = "Send a sign-in code", description = "Texts a one-time code to the number. The same call is used "
			+ "for new and existing customers; the answer never says whether the number has an account.")
	@PostMapping("/otp/send")
	public ApiResponse<OtpService.SentChallenge> sendOtp(@Valid @RequestBody OtpSendRequest request) {
		return ApiResponse.ok("Code sent", phoneAuthService.sendLoginOtp(request.phone()));
	}

	@Operation(summary = "Verify a sign-in code", description = "LOGGED_IN with tokens for an existing customer, or "
			+ "SIGNUP_REQUIRED with a short-lived signupToken for a new number.")
	@PostMapping("/otp/verify")
	public ApiResponse<PhoneLoginResponse> verifyOtp(@Valid @RequestBody OtpVerifyRequest request,
			HttpServletResponse response) {
		PhoneLoginResponse result = phoneAuthService.verifyLoginOtp(request);
		if (result.tokens() == null) {
			return ApiResponse.ok(result);
		}
		return ApiResponse.ok(new PhoneLoginResponse(result.status(), refreshCookies.deliver(result.tokens(), response),
				null, null, result.maskedPhone()));
	}

	@Operation(summary = "Finish phone sign-up", description = "Creates the customer for a verified number and signs them in.")
	@PostMapping("/otp/register")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AuthTokensResponse> register(@Valid @RequestBody PhoneRegisterRequest request,
			HttpServletResponse response) {
		return ApiResponse.ok("Welcome to MiniGaj", refreshCookies.deliver(phoneAuthService.register(request), response));
	}

	@Operation(summary = "PIN login", description = "Quick sign-in on a trusted device: device id + device secret + PIN.")
	@PostMapping("/pin-login")
	public ApiResponse<AuthTokensResponse> pinLogin(@Valid @RequestBody PinLoginRequest request,
			HttpServletResponse response) {
		return ApiResponse.ok(refreshCookies.deliver(devicePinService.login(request), response));
	}

	// --- Signed in -------------------------------------------------------

	@Operation(summary = "Send a code to add / change my phone")
	@SecurityRequirement(name = "bearerAuth")
	@RequirePermission(PermissionCodes.PROFILE_UPDATE_OWN)
	@PostMapping("/phone/send")
	public ApiResponse<OtpService.SentChallenge> sendPhoneCode(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody OtpSendRequest request) {
		return ApiResponse.ok("Code sent", phoneAuthService.sendPhoneVerification(caller, request.phone()));
	}

	@Operation(summary = "Verify my phone", description = "The number becomes verified and can be used to sign in.")
	@SecurityRequirement(name = "bearerAuth")
	@RequirePermission(PermissionCodes.PROFILE_UPDATE_OWN)
	@PostMapping("/phone/verify")
	public ApiResponse<MeResponse> verifyPhone(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody PhoneVerifyRequest request) {
		phoneAuthService.verifyPhone(caller, request);
		return ApiResponse.ok("Phone verified", authService.me(caller));
	}

	@Operation(summary = "Trust this device", description = "Sets a 4-6 digit PIN for quick sign-in on this device. Needs a "
			+ "sign-in from the last few minutes. The device secret is returned once: keep it in secure storage.")
	@SecurityRequirement(name = "bearerAuth")
	@RequirePermission(PermissionCodes.PROFILE_UPDATE_OWN)
	@PostMapping("/devices")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<DeviceRegisteredResponse> registerDevice(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody DeviceRegisterRequest request) {
		return ApiResponse.ok("Device trusted", devicePinService.register(caller, request.deviceName(), request.pin()));
	}

	@Operation(summary = "My trusted devices")
	@SecurityRequirement(name = "bearerAuth")
	@RequirePermission(PermissionCodes.PROFILE_VIEW_OWN)
	@GetMapping("/devices")
	public ApiResponse<List<DeviceResponse>> devices(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller) {
		return ApiResponse.ok(devicePinService.list(caller));
	}

	@Operation(summary = "Remove a trusted device", description = "Its PIN stops working immediately.")
	@SecurityRequirement(name = "bearerAuth")
	@RequirePermission(PermissionCodes.PROFILE_UPDATE_OWN)
	@DeleteMapping("/devices/{deviceId}")
	public ApiResponse<Void> revokeDevice(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable UUID deviceId) {
		devicePinService.revoke(caller, deviceId);
		return ApiResponse.message("Device removed");
	}
}
