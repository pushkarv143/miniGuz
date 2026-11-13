package com.miniGaj.com.party.referral;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** A customer's personal invite code (the original referralCode / noOfRefAllowed). */
@Getter
@Setter
@Entity
@Table(name = "referral_codes")
public class ReferralCode {

	@Id
	@Column(length = 16)
	private String code;

	@Column(nullable = false)
	private Long ownerUserId;

	/** Null = unlimited. */
	private Integer maxUses;

	@Column(nullable = false)
	private int usedCount;

	@Column(nullable = false)
	private boolean active = true;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	public boolean isUsable() {
		return active && (maxUses == null || usedCount < maxUses);
	}
}
