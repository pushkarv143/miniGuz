package com.miniGaj.com.iam.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * A login identity - customer or back-office. Named AppUser to avoid clashing
 * with Spring Security's User and the legacy UserDetails entity.
 */
@Getter
@Setter
@Entity
@Table(name = "users")
public class AppUser {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private UUID uuid;

	@Column(nullable = false, length = 100)
	private String firstName;

	@Column(length = 100)
	private String lastName;

	/** Always stored lower-cased. Null for customers who signed up with a phone only. */
	@Column(length = 254)
	private String email;

	/** E.164 when verified; a verified phone is a login id (unique among live users). */
	@Column(length = 20)
	private String phone;

	/** Set when the phone was proven with an OTP. */
	private Instant phoneVerifiedAt;

	/** Argon2id hash; null for Google-only accounts and pending invitations. */
	private String passwordHash;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private UserType userType;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private UserStatus status;

	@Column(nullable = false)
	private boolean emailVerified;

	private Instant emailVerifiedAt;

	@Column(nullable = false)
	private int failedLoginAttempts;

	/** Temporary brute-force lock; distinct from an admin lock (status = LOCKED). */
	private Instant lockedUntil;

	@Column(nullable = false)
	private boolean forcePasswordChange;

	private Instant passwordChangedAt;

	/** Incremented to invalidate every access token issued to this user. */
	@Column(nullable = false)
	private int tokenVersion;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "branch_id")
	private Branch branch;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "team_id")
	private Team team;

	private Instant lastLoginAt;

	private Long createdBy;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(nullable = false)
	private Instant updatedAt;

	private Instant deletedAt;

	@PrePersist
	void prePersist() {
		if (uuid == null) {
			uuid = UUID.randomUUID();
		}
	}

	public void setEmail(String email) {
		this.email = email == null ? null : email.trim().toLowerCase();
	}

	public boolean isPhoneVerified() {
		return phoneVerifiedAt != null;
	}

	public String getFullName() {
		return lastName == null || lastName.isBlank() ? firstName : firstName + " " + lastName;
	}

	public boolean isTemporarilyLocked(Instant now) {
		return lockedUntil != null && lockedUntil.isAfter(now);
	}
}
