package com.miniGaj.com.iam.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Standard envelope for every IAM endpoint.
 * <pre>
 * { "success": true,  "message": "...", "data": {...} }
 * { "success": false, "error": { "code": "ACCESS_DENIED", "message": "..." } }
 * </pre>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(boolean success, String message, T data, ApiError error) {

	public static <T> ApiResponse<T> ok(T data) {
		return new ApiResponse<>(true, null, data, null);
	}

	public static <T> ApiResponse<T> ok(String message, T data) {
		return new ApiResponse<>(true, message, data, null);
	}

	public static ApiResponse<Void> message(String message) {
		return new ApiResponse<>(true, message, null, null);
	}

	public static ApiResponse<Void> error(String code, String message, Object details) {
		return new ApiResponse<>(false, null, null, new ApiError(code, message, details));
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record ApiError(String code, String message, Object details) {
	}
}
