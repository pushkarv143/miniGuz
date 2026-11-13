package com.miniGaj.com.property.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.miniGaj.com.common.Enum.PlotType;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.ResourceRef;
import com.miniGaj.com.property.PropertyEnums.AreaUnit;
import com.miniGaj.com.property.PropertyEnums.Facing;
import com.miniGaj.com.property.PropertyEnums.OnboardType;
import com.miniGaj.com.property.PropertyEnums.PlotShape;
import com.miniGaj.com.property.PropertyEnums.PlotStatus;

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

/** A piece of land registered on the platform by (or for) its owner. */
@Getter
@Setter
@Entity
@Table(name = "plots")
public class Plot {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private UUID uuid;

	@Column(nullable = false, length = 20, updatable = false)
	private String plotCode;

	@Column(nullable = false)
	private Long ownerUserId;

	private Long registeredByUserId;

	private Long teamId;

	private Long branchId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private OnboardType onboardType;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private PlotStatus status;

	@Column(length = 150)
	private String title;

	private String description;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private PlotType plotType;

	@Column(nullable = false, precision = 14, scale = 2)
	private BigDecimal area;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private AreaUnit areaUnit;

	@Column(name = "area_sq_m", nullable = false, precision = 16, scale = 2)
	private BigDecimal areaSqM;

	@Enumerated(EnumType.STRING)
	@Column(length = 12)
	private PlotShape shape;

	@Enumerated(EnumType.STRING)
	@Column(length = 2)
	private Facing facing;

	@Column(nullable = false)
	private boolean cornerPlot;

	@Column(precision = 6, scale = 2)
	private BigDecimal roadWidthFt;

	@Column(length = 200)
	private String addressLine;

	@Column(length = 100)
	private String village;

	@Column(length = 100)
	private String tehsil;

	@Column(length = 100)
	private String district;

	@Column(nullable = false, length = 100)
	private String state;

	@Column(nullable = false, length = 2)
	private String country = "IN";

	@Column(length = 10)
	private String postalCode;

	@Column(length = 200)
	private String landmark;

	@Column(precision = 9, scale = 6)
	private BigDecimal latitude;

	@Column(precision = 9, scale = 6)
	private BigDecimal longitude;

	@Column(length = 50)
	private String khasraNumber;

	@Column(length = 50)
	private String khataNumber;

	@Column(length = 50)
	private String surveyNumber;

	@Column(length = 50)
	private String plotNumber;

	@Column(length = 50)
	private String registryNumber;

	@Column(precision = 19, scale = 2)
	private BigDecimal askingPrice;

	@Column(precision = 19, scale = 2)
	private BigDecimal marketValue;

	@Column(precision = 19, scale = 2)
	private BigDecimal governmentRate;

	@Column(nullable = false, length = 3)
	private String currency = "INR";

	private Instant kycSubmittedAt;

	private Instant verifiedAt;

	private Long verifiedBy;

	@Column(length = 500)
	private String rejectionReason;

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

	/** OWN = owner, TEAM / BRANCH = the registering employee's team / branch. */
	public ResourceRef resourceRef() {
		return new ResourceRef(ownerUserId, teamId, branchId);
	}

	/**
	 * Whether {@code scope} reaches this plot. Besides owner / team / branch, the agent
	 * who registered the plot for its owner keeps access with an OWN scope.
	 */
	public boolean isReachedBy(AccessScope scope) {
		return scope.covers(resourceRef())
				|| (registeredByUserId != null && registeredByUserId.equals(scope.userId()));
	}

	/** Owner or registering agent: the people who must not verify their own plot. */
	public boolean isInterestedParty(Long userId) {
		return userId != null && (userId.equals(ownerUserId) || userId.equals(registeredByUserId));
	}
}
