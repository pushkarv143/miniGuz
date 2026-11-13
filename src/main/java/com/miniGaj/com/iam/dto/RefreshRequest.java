package com.miniGaj.com.iam.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * Optional body of POST /refresh. Non-browser clients send the token here;
 * browsers omit it and rely on the HttpOnly cookie plus the X-CSRF-Protection header.
 */
public record RefreshRequest(
		@Schema(description = "Omit when using the refresh cookie") @Size(max = 256) String refreshToken) {
}
