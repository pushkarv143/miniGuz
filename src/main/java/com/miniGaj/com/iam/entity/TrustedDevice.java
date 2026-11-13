package com.miniGaj.com.iam.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * A phone/tablet allowed to sign in with a short PIN (the original app's M-PIN).
 * Sign-in needs the device secret, which only that device holds, AND the PIN:
 * a leaked PIN alone is useless, and a stolen device still needs the PIN.
 */
@Getter
@Setter
@Entity
@Table(name = "trusted_devices")
public class TrustedDevice {

	@Id
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private AppUser user;

	@Column(length = 100)
	private String deviceName;

	/** SHA-256 of the 256-bit device secret. */
	@Column(nullable = false, length = 64)
	private String secretHash;

	/** Slow hash (PasswordEncoder): a PIN has little entropy. */
	@Column(nullable = false)
	private String pinHash;

	@Column(nullable = false)
	private int failedAttempts;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	private Instant lastUsedAt;

	private Instant revokedAt;

	@Column(length = 30)
	private String revokeReason;

	public boolean isActive() {
		return revokedAt == null;
	}
}
