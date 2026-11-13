package com.miniGaj.com.rewards;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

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

/** A credit (Rs) a customer earned: for a referral, or from a bonus campaign. */
@Getter
@Setter
@Entity
@Table(name = "rewards")
public class Reward {

	public enum Type {
		REFERRAL, BONUS
	}

	public enum Status {
		AVAILABLE, REDEEMED, EXPIRED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private Type type;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private Status status = Status.AVAILABLE;

	@Column(nullable = false, length = 64)
	private String sourceRef;

	private Long campaignId;

	@Column(nullable = false)
	private LocalDate expiresOn;

	private Instant redeemedAt;

	@Column(length = 100)
	private String redeemedRef;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
