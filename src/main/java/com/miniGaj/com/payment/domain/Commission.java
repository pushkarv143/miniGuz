package com.miniGaj.com.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;

import com.miniGaj.com.iam.security.ResourceRef;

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

/** What an agent earned on one sale (level 0) or as the selling agent's sponsor (level 1). */
@Getter
@Setter
@Entity
@Table(name = "commissions")
public class Commission {

	public enum Status {
		ACCRUED, APPROVED, PAID, CANCELLED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long bookingId;

	@Column(nullable = false)
	private Long agentUserId;

	@Column(nullable = false)
	private int level;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal baseAmount;

	@Column(nullable = false, precision = 5, scale = 2)
	private BigDecimal ratePercent;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private Status status = Status.ACCRUED;

	private Long teamId;

	private Long branchId;

	private Long approvedBy;

	private Instant approvedAt;

	private Long paidBy;

	private Instant paidAt;

	@Column(length = 100)
	private String payoutReference;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	public ResourceRef resourceRef() {
		return new ResourceRef(agentUserId, teamId, branchId);
	}
}
