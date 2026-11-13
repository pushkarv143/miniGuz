package com.miniGaj.com.party.entity;

import java.math.BigDecimal;
import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.miniGaj.com.party.PartyEnums.AddressType;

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

/** A postal address of a user. Indian fields (village, tehsil, district) from the original AddressHelper. */
@Getter
@Setter
@Entity
@Table(name = "addresses")
public class Address {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private AddressType type;

	@Column(nullable = false, length = 200)
	private String line1;

	@Column(length = 200)
	private String line2;

	@Column(length = 100)
	private String village;

	@Column(length = 100)
	private String tehsil;

	@Column(length = 100)
	private String city;

	@Column(length = 100)
	private String district;

	@Column(nullable = false, length = 100)
	private String state;

	/** ISO 3166-1 alpha-2. */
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

	@Column(name = "is_primary", nullable = false)
	private boolean primary;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(nullable = false)
	private Instant updatedAt;
}
