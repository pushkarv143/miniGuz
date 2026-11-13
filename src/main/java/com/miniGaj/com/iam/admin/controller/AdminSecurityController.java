package com.miniGaj.com.iam.admin.controller;

import java.time.Instant;
import java.util.Map;

import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.AdminSessionView;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.AuditFilter;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.AuditLogView;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.LoginAttemptFilter;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.LoginAttemptView;
import com.miniGaj.com.iam.admin.service.AdminAuditService;
import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.api.PageRequests;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin: security & audit", description = "Audit trail, login attempts and sessions across all users")
public class AdminSecurityController {

	private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt");

	private final AdminAuditService service;

	@Operation(summary = "Audit log", description = "Who did what, to which entity, old/new values, IP and user agent.")
	@RequirePermission(PermissionCodes.AUDIT_LOG_VIEW)
	@GetMapping("/audit-logs")
	public ApiResponse<PageResponse<AuditLogView>> auditLogs(
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
			@RequestParam(required = false) Long actorUserId, @RequestParam(required = false) AuditAction action,
			@RequestParam(required = false) String entityType, @RequestParam(required = false) String entityId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
		return ApiResponse.ok(service.auditLogs(new AuditFilter(actorUserId, action, entityType, entityId, from, to),
				PageRequests.of(page, size, null, Map.of(), NEWEST_FIRST)));
	}

	@Operation(summary = "Login attempts", description = "Use success=false for failed logins.")
	@RequirePermission(PermissionCodes.AUDIT_LOG_VIEW)
	@GetMapping("/security/login-attempts")
	public ApiResponse<PageResponse<LoginAttemptView>> loginAttempts(
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
			@RequestParam(required = false) Long userId, @RequestParam(required = false) String email,
			@RequestParam(required = false) Boolean success,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
		return ApiResponse.ok(service.loginAttempts(new LoginAttemptFilter(userId, email, success, from, to),
				PageRequests.of(page, size, null, Map.of(), NEWEST_FIRST)));
	}

	@Operation(summary = "Sessions across users", description = "active=false also returns revoked and expired sessions.")
	@RequirePermission(PermissionCodes.USER_SESSION_VIEW)
	@GetMapping("/sessions")
	public ApiResponse<PageResponse<AdminSessionView>> sessions(
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
			@RequestParam(required = false) Long userId, @RequestParam(defaultValue = "true") boolean active) {
		return ApiResponse.ok(service.sessions(userId, active,
				PageRequests.of(page, size, null, Map.of(), Sort.by(Sort.Direction.DESC, "lastUsedAt"))));
	}
}
