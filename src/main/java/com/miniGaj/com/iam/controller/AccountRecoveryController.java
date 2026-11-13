package com.miniGaj.com.iam.controller;

import java.util.List;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.dto.AcceptInvitationRequest;
import com.miniGaj.com.iam.dto.EmailRequest;
import com.miniGaj.com.iam.dto.InvitationDetailsResponse;
import com.miniGaj.com.iam.dto.ResetPasswordRequest;
import com.miniGaj.com.iam.dto.TokenRequest;
import com.miniGaj.com.iam.service.EmailVerificationService;
import com.miniGaj.com.iam.service.InvitationService;
import com.miniGaj.com.iam.service.PasswordResetService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Public endpoints driven by emailed single-use links. None of them need an access token. */
@RestController
@RequestMapping(AuthController.BASE_PATH)
@RequiredArgsConstructor
@Tag(name = "Account recovery & onboarding", description = "Email verification, password reset and invitations")
public class AccountRecoveryController {

	public static final List<String> PUBLIC_PATHS = List.of(
			AuthController.BASE_PATH + "/email/verify",
			AuthController.BASE_PATH + "/email/resend-verification",
			AuthController.BASE_PATH + "/password/forgot",
			AuthController.BASE_PATH + "/password/reset",
			AuthController.BASE_PATH + "/invitation/validate",
			AuthController.BASE_PATH + "/invitation/accept");

	/** Same answer whether or not the email exists - no account enumeration. */
	private static final String RESET_SENT = "If an account exists for this email, a password reset link has been sent.";
	private static final String VERIFICATION_SENT = "If this email needs verification, a new link has been sent.";

	private final EmailVerificationService emailVerificationService;
	private final PasswordResetService passwordResetService;
	private final InvitationService invitationService;

	@Operation(summary = "Verify email", description = "Consumes the token from the verification email.")
	@PostMapping("/email/verify")
	public ApiResponse<Void> verifyEmail(@Valid @RequestBody TokenRequest request) {
		emailVerificationService.verify(request.token());
		return ApiResponse.message("Email verified");
	}

	@Operation(summary = "Resend verification email", description = "Always returns the same response.")
	@PostMapping("/email/resend-verification")
	public ApiResponse<Void> resendVerification(@Valid @RequestBody EmailRequest request) {
		emailVerificationService.resend(request.email());
		return ApiResponse.message(VERIFICATION_SENT);
	}

	@Operation(summary = "Forgot password", description = "Emails a reset link. Always returns the same response.")
	@PostMapping("/password/forgot")
	public ApiResponse<Void> forgotPassword(@Valid @RequestBody EmailRequest request) {
		passwordResetService.requestReset(request.email());
		return ApiResponse.message(RESET_SENT);
	}

	@Operation(summary = "Reset password", description = "Sets a new password from a reset link and signs out every device.")
	@PostMapping("/password/reset")
	public ApiResponse<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
		passwordResetService.reset(request.token(), request.newPassword());
		return ApiResponse.message("Password has been reset. Please log in with your new password.");
	}

	@Operation(summary = "Validate invitation", description = "Checks an invitation link without consuming it.")
	@PostMapping("/invitation/validate")
	public ApiResponse<InvitationDetailsResponse> validateInvitation(@Valid @RequestBody TokenRequest request) {
		return ApiResponse.ok(invitationService.validate(request.token()));
	}

	@Operation(summary = "Accept invitation", description = "Sets the password and activates the back-office account.")
	@PostMapping("/invitation/accept")
	public ApiResponse<Void> acceptInvitation(@Valid @RequestBody AcceptInvitationRequest request) {
		invitationService.accept(request.token(), request.password());
		return ApiResponse.message("Account activated. You can now log in.");
	}
}
