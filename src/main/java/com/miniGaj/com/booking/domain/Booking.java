package com.miniGaj.com.booking.domain;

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
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

/** A buyer's booking of one listing unit. */
@Getter
@Setter
@Entity
@Table(name = "bookings")
public class Booking {

	public enum Status {
		HELD, BOOKED, PAID, REGISTERED, CANCELLED, EXPIRED;

		public boolean isLive() {
			return this == HELD || this == BOOKED || this == PAID || this == REGISTERED;
		}
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private UUID uuid;

	@Column(nullable = false, length = 20, updatable = false)
	private String bookingNo;

	@Column(nullable = false, updatable = false)
	private Long listingId;

	@Column(nullable = false, updatable = false)
	private Long unitId;

	@Column(nullable = false, updatable = false)
	private Long plotId;

	@Column(nullable = false, updatable = false)
	private Long buyerUserId;

	@Column(nullable = false, updatable = false)
	private Long sellerUserId;

	private Long agentUserId;

	private Long teamId;

	private Long branchId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 12)
	private Status status;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal unitPrice;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal tokenAmount;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal amountPaid = BigDecimal.ZERO;

	@Column(nullable = false, length = 3)
	private String currency = "INR";

	private Instant holdExpiresAt;

	private Instant bookedAt;

	private Instant paidAt;

	private Instant registeredAt;

	@Column(length = 50)
	private String registryNumber;

	private LocalDate registryDate;

	private Instant cancelledAt;

	@Column(length = 500)
	private String cancelReason;

	@Version
	private long version;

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

	/** OWN = the buyer, or the agent the sale is attributed to; TEAM / BRANCH of the listing. */
	public boolean isReachedBy(AccessScope scope) {
		return scope.covers(new ResourceRef(buyerUserId, teamId, branchId))
				|| (agentUserId != null && agentUserId.equals(scope.userId()));
	}

	public BigDecimal balanceDue() {
		return unitPrice.subtract(amountPaid);
	}
}
