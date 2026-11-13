package com.miniGaj.com.iam.dto;

import java.util.Set;
import java.util.UUID;

import com.miniGaj.com.iam.enums.UserType;

public record AuthTokensResponse(
		String accessToken,
		String refreshToken,
		String tokenType,
		long expiresIn,
		UUID sessionId,
		UserSummary user) {

	public record UserSummary(
			Long id,
			String name,
			String email,
			UserType userType,
			Set<String> roles,
			Set<String> permissions,
			boolean forcePasswordChange) {
	}
}
