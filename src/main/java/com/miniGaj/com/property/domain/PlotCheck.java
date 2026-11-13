package com.miniGaj.com.property.domain;

import java.time.Instant;
import java.util.UUID;

import com.miniGaj.com.property.PropertyEnums.CheckResult;
import com.miniGaj.com.property.VerificationCheck;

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

/** Result of one land-verification check on one plot. */
@Getter
@Setter
@Entity
@Table(name = "plot_verification_checks")
public class PlotCheck {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long plotId;

	@Enumerated(EnumType.STRING)
	@Column(name = "check_code", nullable = false, length = 50)
	private VerificationCheck check;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 15)
	private CheckResult result;

	@Column(length = 500)
	private String note;

	private UUID evidenceFileId;

	@Column(nullable = false)
	private Long checkedBy;

	@Column(nullable = false)
	private Instant checkedAt;
}
