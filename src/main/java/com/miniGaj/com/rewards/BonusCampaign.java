package com.miniGaj.com.rewards;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** A bonus offer (the original SystemBonous: category, activate / expire dates). */
@Getter
@Setter
@Entity
@Table(name = "bonus_campaigns")
public class BonusCampaign {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 100)
	private String name;

	@Column(nullable = false, length = 30)
	private String category;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal amount;

	@Column(nullable = false)
	private LocalDate startsOn;

	@Column(nullable = false)
	private LocalDate endsOn;

	@Column(nullable = false)
	private int validDays = 365;

	@Column(nullable = false)
	private boolean active = true;

	private Long createdBy;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	public boolean isRunningOn(LocalDate day) {
		return active && !day.isBefore(startsOn) && !day.isAfter(endsOn);
	}
}
