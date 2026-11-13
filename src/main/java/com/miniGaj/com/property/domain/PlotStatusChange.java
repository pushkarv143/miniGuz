package com.miniGaj.com.property.domain;

import java.time.Instant;

import com.miniGaj.com.property.PropertyEnums.PlotStatus;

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

/** Append-only status history of a plot. */
@Getter
@Setter
@Entity
@Table(name = "plot_status_history")
public class PlotStatusChange {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long plotId;

	@Enumerated(EnumType.STRING)
	@Column(length = 20)
	private PlotStatus fromStatus;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private PlotStatus toStatus;

	private Long changedBy;

	@Column(length = 500)
	private String reason;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
