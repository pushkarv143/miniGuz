package com.miniGaj.com.booking.api;

import java.math.BigDecimal;
import java.util.UUID;

/** What the payment module may ask of bookings. Bookings never call payments. */
public interface BookingApi {

	/** Event published (outbox) when a booking with money paid is cancelled: refund it. */
	String EVENT_CANCELLED_WITH_PAYMENTS = "BOOKING_CANCELLED_WITH_PAYMENTS";
	/** Event published (outbox) when a booking is registered (sale complete). */
	String EVENT_REGISTERED = "BOOKING_REGISTERED";

	record BookingSnapshot(Long id, UUID uuid, String bookingNo, String status, Long buyerUserId, Long sellerUserId,
			Long agentUserId, Long teamId, Long branchId, Long plotId, BigDecimal unitPrice, BigDecimal tokenAmount,
			BigDecimal amountPaid, String currency, String listingTitle) {

		public BigDecimal balanceDue() {
			return unitPrice.subtract(amountPaid);
		}
	}

	/**
	 * Loads a booking the caller's {@code permission} scope reaches (OWN = buyer or the
	 * attributed agent).
	 */
	BookingSnapshot requireReach(UUID bookingId, String permission);

	BookingSnapshot get(Long bookingId);

	/**
	 * Checks that {@code amount} can be paid now (live hold or booking, not more than
	 * the balance; the first payment must cover the token).
	 */
	void validatePayment(Long bookingId, BigDecimal amount);

	/**
	 * Applies captured money: HELD -> BOOKED once the token is covered, -> PAID when
	 * fully paid.
	 *
	 * @throws com.miniGaj.com.iam.exception.ApiException CONFLICT when the booking can no
	 *         longer take money (e.g. the hold expired meanwhile) - the payer must be refunded
	 */
	BookingSnapshot applyPayment(Long bookingId, BigDecimal amount, Long paymentId);

	/**
	 * Like {@link #applyPayment} but reports "cannot take it" as an empty result instead of
	 * an exception - for callers that must keep their transaction (webhook processing,
	 * which then refunds the payer).
	 */
	java.util.Optional<BookingSnapshot> tryApplyPayment(Long bookingId, BigDecimal amount, Long paymentId);

	/** Records money returned to the buyer of a cancelled booking. */
	void applyRefund(Long bookingId, BigDecimal amount);

	/** A unit the buyer owns after a completed (registered) purchase. */
	record OwnedUnit(Long bookingId, UUID bookingUuid, String bookingNo, Long plotId, String listingTitle,
			String unitLabel, BigDecimal unitAreaSqM, BigDecimal purchasePrice, java.time.Instant registeredAt,
			String registryNumber) {
	}

	/** Registered purchases of a buyer, newest first. */
	java.util.List<OwnedUnit> ownedBy(Long buyerUserId);
}
