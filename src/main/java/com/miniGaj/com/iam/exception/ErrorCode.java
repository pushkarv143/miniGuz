package com.miniGaj.com.iam.exception;

import org.springframework.http.HttpStatus;

import lombok.Getter;

/**
 * Stable, client-facing error codes. 401 = not authenticated, 403 = authenticated but not allowed.
 */
@Getter
public enum ErrorCode {

	// --- Authentication (401) ---
	UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Authentication is required"),
	INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid email or password"),
	TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "Access token has expired"),
	TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "Access token is invalid"),
	REFRESH_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "Refresh token is invalid or expired"),
	SESSION_REVOKED(HttpStatus.UNAUTHORIZED, "Session has been revoked"),

	// --- Account state / authorization (403) ---
	ACCESS_DENIED(HttpStatus.FORBIDDEN, "You do not have permission to perform this operation"),
	ACCOUNT_LOCKED(HttpStatus.FORBIDDEN, "Account is locked"),
	ACCOUNT_INACTIVE(HttpStatus.FORBIDDEN, "Account is not active"),
	EMAIL_NOT_VERIFIED(HttpStatus.FORBIDDEN, "Email address is not verified"),
	PASSWORD_CHANGE_REQUIRED(HttpStatus.FORBIDDEN, "Password must be changed before continuing"),
	CSRF_HEADER_MISSING(HttpStatus.FORBIDDEN, "Cookie-based requests must send the X-CSRF-Protection header"),
	TERMS_NOT_ACCEPTED(HttpStatus.FORBIDDEN, "Accept the Terms of Use and Privacy Policy to continue"),

	// --- Not found (404) ---
	USER_NOT_FOUND(HttpStatus.NOT_FOUND, "User not found"),
	ROLE_NOT_FOUND(HttpStatus.NOT_FOUND, "Role not found"),
	PERMISSION_NOT_FOUND(HttpStatus.NOT_FOUND, "Permission not found"),
	SESSION_NOT_FOUND(HttpStatus.NOT_FOUND, "Session not found"),
	DEVICE_NOT_FOUND(HttpStatus.NOT_FOUND, "Device not found"),
	NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found"),
	ADDRESS_NOT_FOUND(HttpStatus.NOT_FOUND, "Address not found"),

	// --- Conflict (409) ---
	DUPLICATE_EMAIL(HttpStatus.CONFLICT, "An account with this email already exists"),
	CONFLICT(HttpStatus.CONFLICT, "The request conflicts with the current state"),
	PHONE_IN_USE(HttpStatus.CONFLICT, "This phone number is already linked to another account"),
	LIMIT_REACHED(HttpStatus.CONFLICT, "Maximum number reached; remove one first"),
	REQUEST_IN_PROGRESS(HttpStatus.CONFLICT, "The same request is still being processed"),
	IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_CONTENT, "This Idempotency-Key was used for a different request"),
	FILE_REJECTED(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "File type not allowed"),
	FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "File is too large"),

	// --- Bad input (400 / 422) ---
	VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Request validation failed"),
	MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Request body is missing or malformed"),
	INVALID_INVITATION(HttpStatus.BAD_REQUEST, "Invitation is invalid"),
	INVITATION_EXPIRED(HttpStatus.BAD_REQUEST, "Invitation has expired"),
	PASSWORD_RESET_INVALID(HttpStatus.BAD_REQUEST, "Password reset link is invalid"),
	PASSWORD_RESET_EXPIRED(HttpStatus.BAD_REQUEST, "Password reset link has expired"),
	EMAIL_VERIFICATION_INVALID(HttpStatus.BAD_REQUEST, "Email verification link is invalid or expired"),
	CURRENT_PASSWORD_INCORRECT(HttpStatus.BAD_REQUEST, "Current password is incorrect"),
	WEAK_PASSWORD(HttpStatus.UNPROCESSABLE_CONTENT, "Password does not meet the password policy"),
	PASSWORD_REUSED(HttpStatus.UNPROCESSABLE_CONTENT, "Password was used recently; choose a different one"),
	WEAK_PIN(HttpStatus.UNPROCESSABLE_CONTENT, "PIN must be 4-6 digits and not a repeated or sequential pattern"),
	OTP_INVALID(HttpStatus.BAD_REQUEST, "The code is incorrect"),
	OTP_EXPIRED(HttpStatus.BAD_REQUEST, "The code has expired or was replaced; request a new one"),
	SIGNUP_TOKEN_INVALID(HttpStatus.BAD_REQUEST, "Sign-up session expired; verify your phone again"),
	REAUTHENTICATION_REQUIRED(HttpStatus.FORBIDDEN, "Sign in again to continue"),

	// --- Google sign-in ---
	GOOGLE_LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "Google sign-in could not be completed"),
	GOOGLE_LOGIN_CODE_INVALID(HttpStatus.BAD_REQUEST, "Sign-in code is invalid or expired; please sign in again"),
	GOOGLE_ACCOUNT_NOT_ALLOWED(HttpStatus.FORBIDDEN, "This account cannot sign in with Google"),
	OAUTH_STATE_INVALID(HttpStatus.BAD_REQUEST, "Sign-in request expired or was tampered with; please try again"),
	FEATURE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "This feature is not configured"),

	// --- Retired endpoints (410) ---
	ENDPOINT_RETIRED(HttpStatus.GONE, "This endpoint has been retired"),

	// --- Throttling / server ---
	RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests; try again later"),
	INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");

	private final HttpStatus status;
	private final String defaultMessage;

	ErrorCode(HttpStatus status, String defaultMessage) {
		this.status = status;
		this.defaultMessage = defaultMessage;
	}
}
