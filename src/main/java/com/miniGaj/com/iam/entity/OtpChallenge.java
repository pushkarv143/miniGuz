package com.miniGaj.com.iam.entity;

import java.time.Instant;
import java.util.UUID;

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

/** One OTP sent to a phone. Only an HMAC of the code is stored. */
@Getter
@Setter
@Entity
@Table(name = "otp_challenges")
public class OtpChallenge {

	public enum Purpose {
		/** Sign in, or start sign-up when the number has no account. */
		LOGIN,
		/** A signed-in user proving a (new) phone number. */
		VERIFY_PHONE
	}

	@Id
	private UUID id;

	/** E.164. */
	@Column(nullable = false, length = 20)
	private String phone;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Purpose purpose;

	/** VERIFY_PHONE only: the signed-in user who asked. */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id")
	private AppUser user;

	@Column(nullable = false, length = 64)
	private String codeHash;

	@Column(nullable = false)
	private int attempts;

	@Column(nullable = false)
	private Instant expiresAt;

	private Instant verifiedAt;

	@Column(length = 64)
	private String signupTokenHash;

	private Instant signupExpiresAt;

	/** Used, replaced by a newer code, or out of attempts. */
	private Instant consumedAt;

	@Column(length = 45)
	private String ipAddress;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	public boolean isOpen(Instant now) {
		return consumedAt == null && verifiedAt == null && expiresAt.isAfter(now);
	}
}
