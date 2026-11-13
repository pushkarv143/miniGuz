package com.miniGaj.com.care;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.ResourceRef;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Periodic site inspections of a customer's plot (the original PropertyCareService). */
@Getter
@Setter
@Entity
@Table(name = "care_contracts")
public class CareContract {

	public enum Plan {
		/** Quarterly visit. */
		BASIC(new BigDecimal("3000"), 90),
		/** Monthly visit. */
		STANDARD(new BigDecimal("6000"), 30),
		/** Fortnightly visit. */
		PREMIUM(new BigDecimal("12000"), 15);

		private final BigDecimal annualPrice;
		private final int intervalDays;

		Plan(BigDecimal annualPrice, int intervalDays) {
			this.annualPrice = annualPrice;
			this.intervalDays = intervalDays;
		}

		public BigDecimal annualPrice() {
			return annualPrice;
		}

		public int intervalDays() {
			return intervalDays;
		}
	}

	public enum Status {
		PENDING, ACTIVE, EXPIRED, CANCELLED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private UUID uuid;

	@Column(nullable = false)
	private Long plotId;

	@Column(nullable = false)
	private Long customerUserId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 12)
	private Plan plan;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private Status status = Status.PENDING;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal annualPrice;

	@Column(nullable = false)
	private int inspectionIntervalDays;

	private LocalDate startDate;

	private LocalDate endDate;

	private LocalDate nextInspectionDue;

	private Long inspectorUserId;

	private Long teamId;

	private Long branchId;

	@Column(length = 500)
	private String cancelReason;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(nullable = false)
	private Instant updatedAt;

	@PrePersist
	void prePersist() {
		if (uuid == null) {
			uuid = UUID.randomUUID();
		}
	}

	/** OWN = the customer or the assigned inspector; TEAM / BRANCH of the plot. */
	public boolean isReachedBy(AccessScope scope) {
		return scope.covers(new ResourceRef(customerUserId, teamId, branchId))
				|| (inspectorUserId != null && inspectorUserId.equals(scope.userId()));
	}
}
