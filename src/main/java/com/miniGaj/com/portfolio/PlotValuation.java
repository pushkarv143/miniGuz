package com.miniGaj.com.portfolio;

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

/** The value of a whole plot on a date (the original currentMarketValue, with history). */
@Getter
@Setter
@Entity
@Table(name = "plot_valuations")
public class PlotValuation {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long plotId;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal value;

	@Column(nullable = false)
	private LocalDate valuedOn;

	@Column(nullable = false, length = 20)
	private String source;

	@Column(length = 500)
	private String note;

	private Long valuedBy;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
