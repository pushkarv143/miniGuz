package com.miniGaj.com.iam.service;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.entity.AuditLog;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.repository.AuditLogRepository;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes security audit events. Joins the caller's transaction, so an audited
 * change and its audit record commit (or roll back) together.
 * Callers must never pass passwords, hashes or raw tokens in old/new values.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

	private final AuditLogRepository auditLogRepository;
	private final JsonMapper jsonMapper;

	@Transactional
	public void record(Long actorUserId, AuditAction action, String entityType, Object entityId,
			Map<String, ?> oldValue, Map<String, ?> newValue) {
		ClientInfo client = ClientInfo.current();
		AuditLog log = new AuditLog();
		log.setActorUserId(actorUserId);
		log.setAction(action);
		log.setEntityType(entityType);
		log.setEntityId(entityId == null ? null : entityId.toString());
		log.setOldValue(toJson(oldValue));
		log.setNewValue(toJson(newValue));
		log.setIpAddress(client.ipAddress());
		log.setUserAgent(client.userAgent());
		auditLogRepository.save(log);
	}

	/**
	 * Commits on its own, independent of the caller's transaction. For events that
	 * must survive the caller failing - e.g. an access denial, which by definition
	 * is followed by an exception that rolls the caller back.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void recordIndependent(Long actorUserId, AuditAction action, String entityType, Object entityId,
			Map<String, ?> oldValue, Map<String, ?> newValue) {
		record(actorUserId, action, entityType, entityId, oldValue, newValue);
	}

	private String toJson(Map<String, ?> value) {
		return value == null || value.isEmpty() ? null : jsonMapper.writeValueAsString(value);
	}
}
