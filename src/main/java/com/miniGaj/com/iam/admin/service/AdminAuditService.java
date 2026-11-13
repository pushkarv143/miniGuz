package com.miniGaj.com.iam.admin.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.AdminSessionView;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.AuditFilter;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.AuditLogView;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.LoginAttemptFilter;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.LoginAttemptView;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.entity.AuditLog;
import com.miniGaj.com.iam.entity.LoginAttempt;
import com.miniGaj.com.iam.repository.AuditLogRepository;
import com.miniGaj.com.iam.repository.LoginAttemptRepository;
import com.miniGaj.com.iam.repository.UserSessionRepository;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Read-only security views: audit trail, login attempts, sessions across all users. */
@Service
@RequiredArgsConstructor
public class AdminAuditService {

	private final AuditLogRepository auditLogRepository;
	private final LoginAttemptRepository loginAttemptRepository;
	private final UserSessionRepository sessionRepository;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	@Transactional(readOnly = true)
	public PageResponse<AuditLogView> auditLogs(AuditFilter filter, Pageable pageable) {
		return PageResponse.of(auditLogRepository.findAll(AdminSpecifications.auditLogs(filter), pageable), this::view);
	}

	@Transactional(readOnly = true)
	public PageResponse<LoginAttemptView> loginAttempts(LoginAttemptFilter filter, Pageable pageable) {
		return PageResponse.of(loginAttemptRepository.findAll(AdminSpecifications.loginAttempts(filter), pageable),
				AdminAuditService::attemptView);
	}

	@Transactional(readOnly = true)
	public PageResponse<AdminSessionView> sessions(Long userId, boolean activeOnly, Pageable pageable) {
		Instant now = clock.instant();
		return PageResponse.of(sessionRepository.findAll(AdminSpecifications.sessions(userId, activeOnly, now), pageable),
				s -> AdminUserService.sessionView(s, now));
	}

	static LoginAttemptView attemptView(LoginAttempt a) {
		return new LoginAttemptView(a.getId(), a.getUserId(), a.getEmail(), a.getLoginMethod(), a.isSuccess(),
				a.getFailureReason(), a.getIpAddress(), a.getUserAgent(), a.getCreatedAt());
	}

	private AuditLogView view(AuditLog log) {
		return new AuditLogView(log.getId(), log.getActorUserId(), log.getAction(), log.getEntityType(),
				log.getEntityId(), json(log.getOldValue()), json(log.getNewValue()), log.getIpAddress(),
				log.getUserAgent(), log.getCreatedAt());
	}

	private JsonNode json(String value) {
		return value == null ? null : jsonMapper.readTree(value);
	}
}
