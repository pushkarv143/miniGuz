package com.miniGaj.com.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** One line of a balanced journal. Never updated or deleted: corrections are new journals. */
@Getter
@Setter
@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private UUID journalId;

	@Column(nullable = false, length = 40, updatable = false)
	private String accountCode;

	@Column(nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal debit = BigDecimal.ZERO;

	@Column(nullable = false, precision = 19, scale = 2, updatable = false)
	private BigDecimal credit = BigDecimal.ZERO;

	private Long bookingId;

	private Long paymentId;

	private Long commissionId;

	@Column(nullable = false, length = 200, updatable = false)
	private String memo;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
