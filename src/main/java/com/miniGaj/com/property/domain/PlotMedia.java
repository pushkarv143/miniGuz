package com.miniGaj.com.property.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.miniGaj.com.property.PropertyEnums.MediaKind;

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

/** A photo or video of a plot. */
@Getter
@Setter
@Entity
@Table(name = "plot_media")
public class PlotMedia {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long plotId;

	@Column(nullable = false)
	private UUID fileId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 5)
	private MediaKind kind;

	@Column(length = 30)
	private String category;

	@Column(length = 200)
	private String caption;

	@Column(name = "is_cover", nullable = false)
	private boolean cover;

	@Column(nullable = false)
	private int sortOrder;

	@Column(precision = 9, scale = 6)
	private BigDecimal latitude;

	@Column(precision = 9, scale = 6)
	private BigDecimal longitude;

	private Long uploadedBy;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
