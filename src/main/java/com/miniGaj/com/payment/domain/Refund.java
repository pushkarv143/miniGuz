package com.miniGaj.com.payment.domain;

import java.math.BigDecimal;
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

@Getter
@Setter
@Entity
@Table(name = "refunds")
public class Refund {

	public enum Status {
		REQUESTED, PROCESSED, REJECTED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long paymentId;

	@Column(nullable = false)
	private Long bookingId;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private Status status = Status.REQUESTED;

	@Column(nullable = false, length = 500)
	private String reason;

	/** Null when the system requested it (late payment, cancelled booking). */
	private Long requestedBy;

	private Long decidedBy;

	private Instant decidedAt;

	@Column(length = 100)
	private String providerRefundId;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
