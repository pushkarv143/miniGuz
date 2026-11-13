package com.miniGaj.com.iam.entity;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.miniGaj.com.iam.enums.AuditAction;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Append-only security audit trail. Never holds passwords or raw tokens. */
@Getter
@Setter
@Entity
@Table(name = "audit_logs")
public class AuditLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** Null for anonymous / system actions. */
	private Long actorUserId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 50)
	private AuditAction action;

	@Column(length = 50)
	private String entityType;

	@Column(length = 64)
	private String entityId;

	/** JSON document. */
	@JdbcTypeCode(SqlTypes.JSON)
	private String oldValue;

	/** JSON document. */
	@JdbcTypeCode(SqlTypes.JSON)
	private String newValue;

	@Column(length = 45)
	private String ipAddress;

	@Column(length = 512)
	private String userAgent;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
