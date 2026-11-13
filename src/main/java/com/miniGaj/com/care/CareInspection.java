package com.miniGaj.com.care;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** One site visit under a care contract. */
@Getter
@Setter
@Entity
@Table(name = "care_inspections")
public class CareInspection {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long contractId;

	@Column(nullable = false)
	private Long inspectorUserId;

	@Column(nullable = false)
	private LocalDate inspectedOn;

	@Column(nullable = false)
	private boolean boundaryIntact;

	@Column(nullable = false)
	private boolean encroachmentFound;

	@Column(nullable = false, length = 2000)
	private String remarks;

	private UUID photoFileId;

	@Column(precision = 9, scale = 6)
	private BigDecimal latitude;

	@Column(precision = 9, scale = 6)
	private BigDecimal longitude;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
