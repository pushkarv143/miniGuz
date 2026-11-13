package com.miniGaj.com.booking.service;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.booking.api.BookingApi;
import com.miniGaj.com.booking.domain.Booking;
import com.miniGaj.com.booking.domain.BookingRepository;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.CurrentUser;
import com.miniGaj.com.listing.api.ListingApi;
import com.miniGaj.com.notification.NotificationService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class BookingApiImpl implements BookingApi {

	private final BookingRepository bookingRepository;
	private final BookingService bookingService;
	private final ListingApi listingApi;
	private final NotificationService notifications;

	@Override
	@Transactional(readOnly = true)
	public BookingSnapshot requireReach(UUID bookingId, String permission) {
		Booking booking = bookingRepository.findByUuid(bookingId).orElseThrow(BookingService::notFound);
		bookingService.requireReach(booking, permission);
		return snapshot(booking);
	}

	@Override
	@Transactional(readOnly = true)
	public BookingSnapshot get(Long bookingId) {
		return snapshot(bookingRepository.findById(bookingId).orElseThrow(BookingService::notFound));
	}

	@Override
	@Transactional(readOnly = true)
	public void validatePayment(Long bookingId, BigDecimal amount) {
		check(bookingRepository.findById(bookingId).orElseThrow(BookingService::notFound), amount);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public BookingSnapshot applyPayment(Long bookingId, BigDecimal amount, Long paymentId) {
		Booking booking = bookingRepository.findByIdForUpdate(bookingId).orElseThrow(BookingService::notFound);
		check(booking, amount);
		Booking.Status from = booking.getStatus();
		booking.setAmountPaid(booking.getAmountPaid().add(amount));
		if (booking.getStatus() == Booking.Status.HELD) {
			listingApi.markBooked(booking.getUnitId(), booking.getBuyerUserId());
			booking.setStatus(Booking.Status.BOOKED);
			booking.setBookedAt(bookingService.now());
			booking.setHoldExpiresAt(null);
		}
		if (booking.getAmountPaid().compareTo(booking.getUnitPrice()) == 0) {
			booking.setStatus(Booking.Status.PAID);
			booking.setPaidAt(bookingService.now());
		}
		// Staff recording counter money are the actor; online payments (webhooks) are the buyer's.
		Long actor = CurrentUser.get().filter(u -> u.userType() == UserType.BACK_OFFICE).map(AuthenticatedUser::userId)
				.orElse(booking.getBuyerUserId());
		bookingService.event(booking, "PAYMENT_RECEIVED", from, booking.getStatus(), amount, actor, "Payment " + paymentId);
		String state = booking.getStatus() == Booking.Status.PAID ? "fully paid" : "confirmed";
		notifications.notifyUser(booking.getBuyerUserId(), "Booking " + booking.getBookingNo() + " " + state,
				"We received Rs " + amount.toPlainString() + " for booking " + booking.getBookingNo() + ". Balance due: Rs "
						+ booking.balanceDue().toPlainString() + ".",
				"MiniGaj: Rs " + amount.toPlainString() + " received for " + booking.getBookingNo() + ".", "BOOKING",
				booking.getBookingNo());
		return snapshot(booking);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public java.util.Optional<BookingSnapshot> tryApplyPayment(Long bookingId, BigDecimal amount, Long paymentId) {
		Booking booking = bookingRepository.findByIdForUpdate(bookingId).orElseThrow(BookingService::notFound);
		if (problem(booking, amount) != null) {
			return java.util.Optional.empty();
		}
		return java.util.Optional.of(applyPayment(bookingId, amount, paymentId));
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void applyRefund(Long bookingId, BigDecimal amount) {
		Booking booking = bookingRepository.findByIdForUpdate(bookingId).orElseThrow(BookingService::notFound);
		if (amount.compareTo(booking.getAmountPaid()) > 0) {
			throw new ApiException(ErrorCode.CONFLICT, "Refund exceeds the amount paid");
		}
		booking.setAmountPaid(booking.getAmountPaid().subtract(amount));
		bookingService.event(booking, "REFUNDED", booking.getStatus(), booking.getStatus(), amount, null, null);
	}

	@Override
	@Transactional(readOnly = true)
	public java.util.List<OwnedUnit> ownedBy(Long buyerUserId) {
		return bookingRepository.findByBuyerUserIdAndStatusIn(buyerUserId, java.util.List.of(Booking.Status.REGISTERED))
				.stream()
				.sorted(java.util.Comparator.comparing(Booking::getRegisteredAt).reversed())
				.map(b -> {
					ListingApi.UnitSnapshot unit = listingApi.unit(b.getUnitId());
					return new OwnedUnit(b.getId(), b.getUuid(), b.getBookingNo(), b.getPlotId(), unit.title(), unit.label(),
							unit.areaSqM(), b.getUnitPrice(), b.getRegisteredAt(), b.getRegistryNumber());
				})
				.toList();
	}

	private void check(Booking booking, BigDecimal amount) {
		ApiException problem = problem(booking, amount);
		if (problem != null) {
			throw problem;
		}
	}

	/** Why {@code amount} cannot be paid now, or null when it can. */
	private ApiException problem(Booking booking, BigDecimal amount) {
		boolean liveHold = booking.getStatus() == Booking.Status.HELD
				&& booking.getHoldExpiresAt() != null && booking.getHoldExpiresAt().isAfter(bookingService.now());
		if (!liveHold && booking.getStatus() != Booking.Status.BOOKED) {
			return new ApiException(ErrorCode.CONFLICT, booking.getStatus() == Booking.Status.HELD
					? "The reservation expired; book the unit again" : "A " + booking.getStatus() + " booking takes no payments");
		}
		if (amount.signum() <= 0 || amount.compareTo(booking.balanceDue()) > 0) {
			return new ApiException(ErrorCode.VALIDATION_FAILED, "Amount must be between 1 and the balance due ("
					+ booking.balanceDue().toPlainString() + ")");
		}
		if (booking.getStatus() == Booking.Status.HELD && amount.compareTo(booking.getTokenAmount()) < 0) {
			return new ApiException(ErrorCode.VALIDATION_FAILED, "The first payment must cover the booking token ("
					+ booking.getTokenAmount().toPlainString() + ")");
		}
		return null;
	}

	private BookingSnapshot snapshot(Booking b) {
		return new BookingSnapshot(b.getId(), b.getUuid(), b.getBookingNo(), b.getStatus().name(), b.getBuyerUserId(),
				b.getSellerUserId(), b.getAgentUserId(), b.getTeamId(), b.getBranchId(), b.getPlotId(), b.getUnitPrice(),
				b.getTokenAmount(), b.getAmountPaid(), b.getCurrency(), listingApi.unit(b.getUnitId()).title());
	}
}
