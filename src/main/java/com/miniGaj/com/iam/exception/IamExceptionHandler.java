package com.miniGaj.com.iam.exception;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.miniGaj.com.iam.api.ApiResponse;

import lombok.extern.slf4j.Slf4j;

/**
 * Maps exceptions from IAM controllers to the standard error envelope.
 * Global: every module answers errors with the same envelope and error codes.
 */
@Slf4j
@RestControllerAdvice(basePackages = "com.miniGaj.com")
public class IamExceptionHandler {

	public record FieldViolation(String field, String message) {
	}

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<ApiResponse<Void>> handleApi(ApiException e) {
		return build(e.getErrorCode(), e.getMessage(), e.getDetails());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException e) {
		List<FieldViolation> violations = e.getBindingResult().getFieldErrors().stream()
				.map(fe -> new FieldViolation(fe.getField(), fe.getDefaultMessage()))
				.toList();
		return build(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.getDefaultMessage(), violations);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ApiResponse<Void>> handleUnreadable(HttpMessageNotReadableException e) {
		return build(ErrorCode.MALFORMED_REQUEST, ErrorCode.MALFORMED_REQUEST.getDefaultMessage(), null);
	}

	@ExceptionHandler({ MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class,
			HandlerMethodValidationException.class })
	public ResponseEntity<ApiResponse<Void>> handleBadParameter(Exception e) {
		String message = e instanceof MethodArgumentTypeMismatchException mismatch
				? "Invalid value for parameter '" + mismatch.getName() + "'"
				: ErrorCode.VALIDATION_FAILED.getDefaultMessage();
		return build(ErrorCode.VALIDATION_FAILED, message, null);
	}

	@ExceptionHandler(org.springframework.web.multipart.support.MissingServletRequestPartException.class)
	public ResponseEntity<ApiResponse<Void>> handleMissingPart(
			org.springframework.web.multipart.support.MissingServletRequestPartException e) {
		return build(ErrorCode.VALIDATION_FAILED, "Missing part '" + e.getRequestPartName() + "'",
				List.of(new FieldViolation(e.getRequestPartName(), "is required")));
	}

	@ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
	public ResponseEntity<ApiResponse<Void>> handleMediaType(org.springframework.web.HttpMediaTypeNotSupportedException e) {
		return build(ErrorCode.MALFORMED_REQUEST, "Unsupported content type " + e.getContentType(), null);
	}

	/** Someone else changed the same record first (optimistic locking): the client should reload and retry. */
	@ExceptionHandler(org.springframework.orm.ObjectOptimisticLockingFailureException.class)
	public ResponseEntity<ApiResponse<Void>> handleConcurrentChange(Exception e) {
		return build(ErrorCode.CONFLICT, "The record was changed by someone else; reload and try again", null);
	}

	@ExceptionHandler(AuthenticationException.class)
	public ResponseEntity<ApiResponse<Void>> handleAuthentication(AuthenticationException e) {
		return build(ErrorCode.UNAUTHENTICATED, ErrorCode.UNAUTHENTICATED.getDefaultMessage(), null);
	}

	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException e) {
		return build(ErrorCode.ACCESS_DENIED, ErrorCode.ACCESS_DENIED.getDefaultMessage(), null);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception e) {
		log.error("Unhandled exception in IAM endpoint", e);
		// Never leak internals to the client.
		return build(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.getDefaultMessage(), null);
	}

	private static ResponseEntity<ApiResponse<Void>> build(ErrorCode code, String message, Object details) {
		return ResponseEntity.status(code.getStatus()).body(ApiResponse.error(code.name(), message, details));
	}
}
