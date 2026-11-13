package com.miniGaj.com.booking.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.miniGaj.com.booking.domain.Booking;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

public final class BookingDtos {

	private BookingDtos() {
	}

	public record BookRequest(
			@NotNull UUID listingId,
			@NotNull Long unitId,
			@Schema(description = "Optional agent code (AG001001) to credit the agent who helped") @Size(max = 20) String agentCode,
			@Schema(description = "Staff only: the customer the unit is reserved for (walk-in / phone booking). "
					+ "Customers always book for themselves.") Long customerUserId) {
	}

	public record CancelRequest(@NotBlank @Size(max = 500) String reason) {
	}

	public record RegistryRequest(@NotBlank @Size(max = 50) String registryNumber, @NotNull @PastOrPresent LocalDate registryDate) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record BookingView(
			UUID id,
			String bookingNo,
			Booking.Status status,
			UUID listingId,
			String listingCode,
			String listingTitle,
			Long unitId,
			int unitNo,
			String unitLabel,
			BigDecimal unitAreaSqM,
			BigDecimal unitPrice,
			BigDecimal tokenAmount,
			BigDecimal amountPaid,
			BigDecimal balanceDue,
			String currency,
			Long buyerUserId,
			Long agentUserId,
			Instant holdExpiresAt,
			Instant bookedAt,
			Instant paidAt,
			Instant registeredAt,
			String registryNumber,
			LocalDate registryDate,
			String cancelReason,
			Location location,
			List<EventView> events,
			Instant createdAt) {
	}

	/** The exact plot location, shown to the buyer once the token is paid. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Location(String plotCode, String village, String district, String state, BigDecimal latitude,
			BigDecimal longitude) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record EventView(String type, Booking.Status from, Booking.Status to, BigDecimal amount, Long actorUserId,
			String note, Instant at) {
	}
}
