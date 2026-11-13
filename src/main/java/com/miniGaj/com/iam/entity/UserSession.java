package com.miniGaj.com.iam.entity;

import java.time.Instant;
import java.util.UUID;

import com.miniGaj.com.iam.enums.LoginMethod;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** One device login = one refresh-token family. */
@Getter
@Setter
@Entity
@Table(name = "user_sessions")
public class UserSession {

	@Id
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private AppUser user;

	/** SHA-256 of the current refresh token. */
	@Column(nullable = false, length = 64)
	private String refreshTokenHash;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private LoginMethod loginMethod;

	@Column(length = 128)
	private String deviceId;

	private String deviceName;

	@Column(length = 45)
	private String ipAddress;

	@Column(length = 512)
	private String userAgent;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@Column(nullable = false)
	private Instant lastUsedAt;

	@Column(nullable = false)
	private Instant expiresAt;

	private Instant revokedAt;

	@Column(length = 40)
	private String revokeReason;

	public boolean isActive(Instant now) {
		return revokedAt == null && expiresAt.isAfter(now);
	}
}
