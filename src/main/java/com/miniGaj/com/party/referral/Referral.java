package com.miniGaj.com.party.referral;

import java.time.Instant;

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

/** Who invited whom. Qualifies at the referred customer's first successful payment. */
@Getter
@Setter
@Entity
@Table(name = "referrals")
public class Referral {

	public enum Status {
		PENDING, QUALIFIED, REWARDED, REJECTED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long referrerUserId;

	@Column(nullable = false)
	private Long referredUserId;

	@Column(nullable = false, length = 16)
	private String code;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Status status;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	private Instant qualifiedAt;

	private Instant rewardedAt;
}
