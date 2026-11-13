package com.miniGaj.com.listing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.miniGaj.com.common.Enum.PlotType;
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

/** A verified plot offered for sale, whole or in units. */
@Getter
@Setter
@Entity
@Table(name = "listings")
public class Listing {

	public enum Status {
		DRAFT, PUBLISHED, PAUSED, SOLD_OUT, CLOSED;

		public boolean isOpen() {
			return this == DRAFT || this == PUBLISHED || this == PAUSED;
		}
	}

	public enum SaleMode {
		/** One buyer takes the whole plot (one unit). */
		WHOLE,
		/** The plot is split into units for several buyers. */
		SHARED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private UUID uuid;

	@Column(nullable = false, length = 20, updatable = false)
	private String listingCode;

	@Column(nullable = false, updatable = false)
	private Long plotId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 12)
	private Status status;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 6)
	private SaleMode saleMode;

	@Column(nullable = false, length = 150)
	private String title;

	private String description;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private PlotType plotType;

	@Column(name = "area_sq_m", nullable = false, precision = 16, scale = 2)
	private BigDecimal areaSqM;

	@Column(length = 100)
	private String village;

	@Column(length = 100)
	private String district;

	@Column(nullable = false, length = 100)
	private String state;

	@Column(precision = 9, scale = 6)
	private BigDecimal latitude;

	@Column(precision = 9, scale = 6)
	private BigDecimal longitude;

	@Column(nullable = false)
	private Long sellerUserId;

	private Long agentUserId;

	private Long teamId;

	private Long branchId;

	@Column(nullable = false, length = 3)
	private String currency = "INR";

	/** Share of a unit's price paid as booking token. */
	@Column(nullable = false, precision = 5, scale = 2)
	private BigDecimal tokenPercent = BigDecimal.TEN;

	private Instant publishedAt;

	private Instant closedAt;

	@Column(nullable = false, updatable = false)
	private Long createdBy;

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

	/** Staff reach: seller (OWN), the agent who brought the plot, its team / branch. */
	public boolean isReachedBy(AccessScope scope) {
		return scope.covers(new ResourceRef(sellerUserId, teamId, branchId))
				|| (agentUserId != null && agentUserId.equals(scope.userId()));
	}
}
