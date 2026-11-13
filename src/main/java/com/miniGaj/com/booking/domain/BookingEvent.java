package com.miniGaj.com.booking.domain;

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
import lombok.Getter;
import lombok.Setter;

/** One entry of a booking's append-only history. */
@Getter
@Setter
@Entity
@Table(name = "booking_events")
public class BookingEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long bookingId;

	@Column(nullable = false, length = 30)
	private String type;

	@Enumerated(EnumType.STRING)
	@Column(length = 12)
	private Booking.Status fromStatus;

	@Enumerated(EnumType.STRING)
	@Column(length = 12)
	private Booking.Status toStatus;

	@Column(precision = 19, scale = 2)
	private BigDecimal amount;

	private Long actorUserId;

	@Column(length = 500)
	private String note;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
