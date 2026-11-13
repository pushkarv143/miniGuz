package com.miniGaj.com.listing.domain;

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
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

/** One sellable part of a listing (the whole plot for WHOLE listings). */
@Getter
@Setter
@Entity
@Table(name = "listing_units")
public class ListingUnit {

	public enum Status {
		AVAILABLE,
		/** Reserved for a buyer while they pay the token (time-boxed). */
		HELD,
		/** Token paid. */
		BOOKED,
		/** Fully paid and registered. */
		SOLD
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long listingId;

	@Column(nullable = false)
	private int unitNo;

	@Column(length = 50)
	private String label;

	@Column(name = "area_sq_m", nullable = false, precision = 16, scale = 2)
	private BigDecimal areaSqM;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal price;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private Status status = Status.AVAILABLE;

	private Long heldByUserId;

	private Instant heldUntil;

	@Version
	private long version;
}
