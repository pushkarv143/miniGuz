package com.miniGaj.com.iam.dto;

import java.time.Instant;
import java.util.UUID;

import com.miniGaj.com.iam.enums.LoginMethod;

public record SessionResponse(
		UUID id,
		String deviceName,
		String browser,
		String operatingSystem,
		String ipAddress,
		LoginMethod loginMethod,
		Instant createdAt,
		Instant lastUsedAt,
		Instant expiresAt,
		boolean current) {
}
