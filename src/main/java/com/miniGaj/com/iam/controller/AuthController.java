package com.miniGaj.com.iam.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.dto.AuthTokensResponse;
import com.miniGaj.com.iam.dto.ChangePasswordRequest;
import com.miniGaj.com.iam.dto.CustomerRegisterRequest;
import com.miniGaj.com.iam.dto.LoginRequest;
import com.miniGaj.com.iam.dto.MeResponse;
import com.miniGaj.com.iam.dto.RefreshRequest;
import com.miniGaj.com.iam.dto.SessionResponse;
import com.miniGaj.com.iam.dto.UpdateProfileRequest;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RefreshTokenCookies;
import com.miniGaj.com.iam.security.RequirePermission;
import com.miniGaj.com.iam.service.AuthService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(AuthController.BASE_PATH)
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Registration, login, tokens, sessions and the current user")
public class AuthController {

	public static final String BASE_PATH = "/api/v1/auth";
	public static final String REGISTER_CUSTOMER = BASE_PATH + "/customer/register";
	public static final String LOGIN = BASE_PATH + "/login";
	public static final String BACKOFFICE_LOGIN = BASE_PATH + "/backoffice/login";
	public static final String REFRESH = BASE_PATH + "/refresh";

	/** Endpoints reachable without an access token. */
	public static final List<String> PUBLIC_PATHS = List.of(REGISTER_CUSTOMER, LOGIN, BACKOFFICE_LOGIN, REFRESH);

	private final AuthService authService;
	private final RefreshTokenCookies refreshCookies;

	@Operation(summary = "Register a customer", description = "Public sign-up. Creates a CUSTOMER account with the CUSTOMER role only.")
	@PostMapping("/customer/register")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<Void> registerCustomer(@Valid @RequestBody CustomerRegisterRequest request) {
		authService.registerCustomer(request);
		return ApiResponse.message("Registration successful. Please verify your email.");
	}

	@Operation(summary = "Customer login", description = "Email + password login for customers. Back-office accounts are rejected here.")
	@PostMapping("/login")
	public ApiResponse<AuthTokensResponse> login(@Valid @RequestBody LoginRequest request,
			HttpServletResponse response) {
		return ApiResponse.ok(refreshCookies.deliver(authService.login(request, UserType.CUSTOMER), response));
	}

	@Operation(summary = "Back-office login", description = "Email + password login for employees. Customer accounts are rejected here.")
	@PostMapping("/backoffice/login")
	public ApiResponse<AuthTokensResponse> backOfficeLogin(@Valid @RequestBody LoginRequest request,
			HttpServletResponse response) {
		return ApiResponse.ok(refreshCookies.deliver(authService.login(request, UserType.BACK_OFFICE), response));
	}

	@Operation(summary = "Refresh tokens", description = "Rotates the refresh token (from the body, or the HttpOnly cookie + "
			+ RefreshTokenCookies.CSRF_HEADER + " header). Re-using an old refresh token revokes the session.")
	@PostMapping("/refresh")
	public ApiResponse<AuthTokensResponse> refresh(@Valid @RequestBody(required = false) RefreshRequest request,
			HttpServletRequest httpRequest, HttpServletResponse response) {
		String token = refreshCookies.resolve(request == null ? null : request.refreshToken(), httpRequest);
		return ApiResponse.ok(refreshCookies.deliver(authService.refresh(token), response));
	}

	@Operation(summary = "Current user", description = "Identity, roles, effective permissions and scopes.")
	@SecurityRequirement(name = "bearerAuth")
	@GetMapping("/me")
	public ApiResponse<MeResponse> me(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller) {
		return ApiResponse.ok(authService.me(caller));
	}

	@Operation(summary = "Update my profile", description = "Name and phone only; email, account type and access are managed elsewhere.")
	@SecurityRequirement(name = "bearerAuth")
	@RequirePermission(PermissionCodes.PROFILE_UPDATE_OWN)
	@PutMapping("/me")
	public ApiResponse<MeResponse> updateMe(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody UpdateProfileRequest request) {
		return ApiResponse.ok("Profile updated", authService.updateProfile(caller, request));
	}

	@Operation(summary = "Logout", description = "Revokes the current session.")
	@SecurityRequirement(name = "bearerAuth")
	@PostMapping("/logout")
	public ApiResponse<Void> logout(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			HttpServletResponse response) {
		authService.logout(caller);
		refreshCookies.clear(response);
		return ApiResponse.message("Logged out");
	}

	@Operation(summary = "Logout everywhere", description = "Revokes every session and invalidates all access tokens.")
	@SecurityRequirement(name = "bearerAuth")
	@PostMapping("/logout-all")
	public ApiResponse<Void> logoutAll(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			HttpServletResponse response) {
		authService.logoutAll(caller);
		refreshCookies.clear(response);
		return ApiResponse.message("Logged out from all devices");
	}

	@Operation(summary = "Change password", description = "Requires the current password. Signs out other devices unless revokeOtherSessions=false.")
	@SecurityRequirement(name = "bearerAuth")
	@PostMapping("/password/change")
	public ApiResponse<Void> changePassword(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody ChangePasswordRequest request) {
		authService.changePassword(caller, request);
		return ApiResponse.message("Password changed");
	}

	@Operation(summary = "My active sessions")
	@SecurityRequirement(name = "bearerAuth")
	@GetMapping("/sessions")
	public ApiResponse<List<SessionResponse>> sessions(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller) {
		return ApiResponse.ok(authService.sessions(caller));
	}

	@Operation(summary = "Revoke one of my sessions")
	@SecurityRequirement(name = "bearerAuth")
	@DeleteMapping("/sessions/{sessionId}")
	public ApiResponse<Void> revokeSession(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable UUID sessionId) {
		authService.revokeSession(caller, sessionId);
		return ApiResponse.message("Session revoked");
	}
}
