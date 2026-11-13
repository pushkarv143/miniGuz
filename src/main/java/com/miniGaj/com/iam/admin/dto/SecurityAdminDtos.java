package com.miniGaj.com.iam.admin.dto;

import java.time.Instant;
import java.util.UUID;

import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.LoginMethod;

import tools.jackson.databind.JsonNode;

public final class SecurityAdminDtos {

	private SecurityAdminDtos() {
	}

	public record AuditLogView(Long id, Long actorUserId, AuditAction action, String entityType, String entityId,
			JsonNode oldValue, JsonNode newValue, String ipAddress, String userAgent, Instant createdAt) {
	}

	public record LoginAttemptView(Long id, Long userId, String email, LoginMethod loginMethod, boolean success,
			String failureReason, String ipAddress, String userAgent, Instant createdAt) {
	}

	public record AdminSessionView(UUID id, Long userId, String userEmail, String deviceName, String ipAddress,
			String userAgent, LoginMethod loginMethod, Instant createdAt, Instant lastUsedAt, Instant expiresAt,
			Instant revokedAt, String revokeReason, boolean active) {
	}

	public record AuditFilter(Long actorUserId, AuditAction action, String entityType, String entityId,
			Instant from, Instant to) {
	}

	public record LoginAttemptFilter(Long userId, String email, Boolean success, Instant from, Instant to) {
	}
}
