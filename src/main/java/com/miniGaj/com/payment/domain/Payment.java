package com.miniGaj.com.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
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

@Getter
@Setter
@Entity
@Table(name = "payments")
public class Payment {

	public enum Status {
		CREATED, SUCCEEDED, FAILED, UNAPPLIED, REFUNDED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private UUID uuid;

	@Column(nullable = false, length = 20, updatable = false)
	private String paymentNo;

	@Column(nullable = false, updatable = false)
	private Long bookingId;

	@Column(nullable = false, updatable = false)
	private Long payerUserId;

	private Long agentUserId;

	private Long teamId;

	private Long branchId;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal amount;

	@Column(nullable = false, length = 3)
	private String currency = "INR";

	@Column(nullable = false, length = 20)
	private String provider;

	@Column(nullable = false, length = 100)
	private String providerOrderId;

	@Column(length = 100)
	private String providerPaymentId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 12)
	private Status status = Status.CREATED;

	@Column(length = 500)
	private String failureReason;

	private Instant capturedAt;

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

	/** OWN = the payer or the attributed agent; TEAM / BRANCH of the sale. */
	public boolean isReachedBy(AccessScope scope) {
		return scope.covers(new ResourceRef(payerUserId, teamId, branchId))
				|| (agentUserId != null && agentUserId.equals(scope.userId()));
	}
}
