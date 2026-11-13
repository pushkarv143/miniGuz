package com.miniGaj.com.booking.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.booking.api.BookingApi;
import com.miniGaj.com.booking.domain.Booking;
import com.miniGaj.com.booking.domain.BookingEvent;
import com.miniGaj.com.booking.domain.BookingEventRepository;
import com.miniGaj.com.booking.domain.BookingRepository;
import com.miniGaj.com.booking.web.BookingDtos.BookingView;
import com.miniGaj.com.booking.web.BookingDtos.EventView;
import com.miniGaj.com.booking.web.BookingDtos.Location;
import com.miniGaj.com.common.db.Sequences;
import com.miniGaj.com.common.outbox.OutboxService;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.CurrentUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.listing.api.ListingApi;
import com.miniGaj.com.listing.api.ListingApi.UnitSnapshot;
import com.miniGaj.com.notification.NotificationService;
import com.miniGaj.com.party.agent.AgentProfile;
import com.miniGaj.com.party.agent.AgentProfileRepository;
import com.miniGaj.com.party.repository.CustomerProfileRepository;
import com.miniGaj.com.party.service.ConsentService;
import com.miniGaj.com.property.api.PropertyApi;
import com.miniGaj.com.property.api.PropertyApi.PlotSnapshot;

import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;

/** Booking life cycle (the original PropertiesBookDetails / PropertiesBookHistory). */
@Service
@RequiredArgsConstructor
public class BookingService {

	private static final DateTimeFormatter YEAR = DateTimeFormatter.ofPattern("yy").withZone(ZoneOffset.UTC);
	static final int MAX_OPEN_HOLDS = 3;
	private static final EnumSet<Booking.Status> LOCATION_VISIBLE = EnumSet.of(Booking.Status.BOOKED, Booking.Status.PAID,
			Booking.Status.REGISTERED);

	private final BookingRepository bookingRepository;
	private final BookingEventRepository eventRepository;
	private final ListingApi listingApi;
	private final PropertyApi propertyApi;
	private final AgentProfileRepository agentRepository;
	private final CustomerProfileRepository customerProfileRepository;
	private final ConsentService consentService;
	private final AppUserRepository userRepository;
	private final AuthorizationService authorizationService;
	private final NotificationService notifications;
	private final OutboxService outbox;
	private final Sequences sequences;
	private final Clock clock;
	@Value("${booking.hold-duration:15m}")
	private Duration holdDuration;

	/**
	 * Reserves a unit for the buyer; they then have {@code booking.hold-duration} to pay the token.
	 * Customers book for themselves; staff book for a walk-in or phone customer ({@code customerUserId}).
	 */
	@Transactional
	public BookingView book(AuthenticatedUser caller, UUID listingId, Long unitId, String agentCode, Long customerUserId) {
		boolean assisted = caller.userType() == UserType.BACK_OFFICE;
		Long buyerId = buyerFor(caller, customerUserId);
		if (!assisted) {
			consentService.requireRequiredAccepted(buyerId);
		}
		if (bookingRepository.countByBuyerUserIdAndStatus(buyerId, Booking.Status.HELD) >= MAX_OPEN_HOLDS) {
			throw new ApiException(ErrorCode.LIMIT_REACHED, "Pay or release your open reservations first");
		}
		// An agent booking at the counter earns the sale unless another agent's code is given.
		Long agentId = assisted && (agentCode == null || agentCode.isBlank()) && isActiveAgent(caller.userId())
				? caller.userId()
				: attributedAgent(buyerId, agentCode);
		Instant now = clock.instant();
		UnitSnapshot unit = listingApi.hold(listingId, unitId, buyerId, now.plus(holdDuration));

		Booking booking = new Booking();
		booking.setBookingNo("BKG-" + YEAR.format(now) + "-" + String.format("%06d", sequences.next("booking_no_seq")));
		booking.setListingId(unit.listingId());
		booking.setUnitId(unit.unitId());
		booking.setPlotId(unit.plotId());
		booking.setBuyerUserId(buyerId);
		booking.setSellerUserId(unit.sellerUserId());
		booking.setAgentUserId(agentId != null ? agentId : unit.agentUserId());
		booking.setTeamId(unit.teamId());
		booking.setBranchId(unit.branchId());
		booking.setStatus(Booking.Status.HELD);
		booking.setUnitPrice(unit.price());
		booking.setTokenAmount(unit.price().multiply(unit.tokenPercent()).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
				.max(BigDecimal.ONE).min(unit.price()));
		booking.setHoldExpiresAt(now.plus(holdDuration));
		try {
			booking = bookingRepository.saveAndFlush(booking);
		} catch (DataIntegrityViolationException e) {
			throw new ApiException(ErrorCode.CONFLICT, "This unit was just taken by another buyer");
		}
		if (assisted) {
			// The rollback also releases the unit when staff book outside their scope.
			requireReach(booking, PermissionCodes.BOOKING_CREATE);
		}
		event(booking, "HELD", null, Booking.Status.HELD, null, caller.userId(),
				(assisted ? "Reserved at the office" : "Reserved online") + " for " + holdDuration.toMinutes() + " minutes");
		notifications.notifyUser(buyerId, "Unit reserved: " + booking.getBookingNo(),
				(assisted ? "We reserved " : "You reserved ") + unit.label() + " of " + unit.title()
						+ (assisted ? " for you" : "") + " (booking " + booking.getBookingNo() + "). Pay the token of Rs "
						+ booking.getTokenAmount().toPlainString() + " within " + holdDuration.toMinutes()
						+ " minutes to confirm it; otherwise the unit is released.",
				"MiniGaj: " + booking.getBookingNo() + " reserved; pay the token within " + holdDuration.toMinutes()
						+ " min to confirm.", "BOOKING", booking.getBookingNo());
		return view(booking);
	}

	private Long buyerFor(AuthenticatedUser caller, Long customerUserId) {
		if (caller.userType() == UserType.CUSTOMER) {
			if (customerUserId != null && !customerUserId.equals(caller.userId())) {
				throw new ApiException(ErrorCode.ACCESS_DENIED, "Customers book for themselves");
			}
			return caller.userId();
		}
		if (caller.userType() != UserType.BACK_OFFICE) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "Bookings are made by the buying customer");
		}
		if (customerUserId == null) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Choose the customer you are booking for (customerUserId)");
		}
		return userRepository.findById(customerUserId)
				.filter(u -> u.getUserType() == UserType.CUSTOMER && u.getDeletedAt() == null)
				.map(u -> u.getId())
				.orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND, "Customer not found"));
	}

	private boolean isActiveAgent(Long userId) {
		return agentRepository.findById(userId).filter(a -> a.getStatus() == AgentProfile.Status.ACTIVE).isPresent();
	}

	@Transactional
	public BookingView cancel(UUID bookingId, String reason) {
		Booking booking = bookingRepository.findByUuidForUpdate(bookingId).orElseThrow(BookingService::notFound);
		requireReach(booking, PermissionCodes.BOOKING_CANCEL);
		boolean staff = CurrentUser.get().map(u -> u.userType() == UserType.BACK_OFFICE).orElse(false);
		if (booking.getStatus() == Booking.Status.PAID && !staff) {
			throw new ApiException(ErrorCode.CONFLICT, "A fully paid booking is cancelled by our team; please contact support");
		}
		if (!EnumSet.of(Booking.Status.HELD, Booking.Status.BOOKED, Booking.Status.PAID).contains(booking.getStatus())) {
			throw new ApiException(ErrorCode.CONFLICT, "A " + booking.getStatus() + " booking cannot be cancelled");
		}
		Booking.Status from = booking.getStatus();
		booking.setStatus(Booking.Status.CANCELLED);
		booking.setCancelledAt(clock.instant());
		booking.setCancelReason(reason.trim());
		listingApi.release(booking.getUnitId());
		event(booking, "CANCELLED", from, Booking.Status.CANCELLED, null, callerId(), reason.trim());
		if (booking.getAmountPaid().signum() > 0) {
			// Refunds are the payment module's job; it consumes this event.
			outbox.publish(BookingApi.EVENT_CANCELLED_WITH_PAYMENTS, "BOOKING", booking.getId(),
					Map.of("bookingId", booking.getId(), "amountPaid", booking.getAmountPaid().toPlainString()));
		}
		notifications.notifyUser(booking.getBuyerUserId(), "Booking " + booking.getBookingNo() + " cancelled",
				"Your booking " + booking.getBookingNo() + " was cancelled: " + reason.trim()
						+ (booking.getAmountPaid().signum() > 0 ? "\nThe amount you paid will be refunded." : ""),
				null, "BOOKING", booking.getBookingNo());
		return view(booking);
	}

	/** PAID -> REGISTERED once the sale deed is registered; the unit is SOLD. */
	@Transactional
	public BookingView register(UUID bookingId, String registryNumber, LocalDate registryDate) {
		Booking booking = bookingRepository.findByUuidForUpdate(bookingId).orElseThrow(BookingService::notFound);
		requireReach(booking, PermissionCodes.BOOKING_UPDATE);
		if (booking.getStatus() != Booking.Status.PAID) {
			throw new ApiException(ErrorCode.CONFLICT, "Only fully PAID bookings can be registered");
		}
		booking.setStatus(Booking.Status.REGISTERED);
		booking.setRegisteredAt(clock.instant());
		booking.setRegistryNumber(registryNumber.trim());
		booking.setRegistryDate(registryDate);
		listingApi.markSold(booking.getUnitId(), callerId());
		event(booking, "REGISTERED", Booking.Status.PAID, Booking.Status.REGISTERED, null, callerId(),
				"Registry " + registryNumber.trim());
		outbox.publish(BookingApi.EVENT_REGISTERED, "BOOKING", booking.getId(), Map.of("bookingId", booking.getId(),
				"buyerUserId", booking.getBuyerUserId(), "plotId", booking.getPlotId()));
		for (Long party : List.of(booking.getBuyerUserId(), booking.getSellerUserId())) {
			notifications.notifyUser(party, "Registry done for " + booking.getBookingNo(),
					"The sale of booking " + booking.getBookingNo() + " is registered (registry " + registryNumber.trim()
							+ "). Congratulations!",
					"MiniGaj: registry done for " + booking.getBookingNo() + ".", "BOOKING", booking.getBookingNo());
		}
		return view(booking);
	}

	/** Releases units whose buyer did not pay the token in time. Safe on several instances. */
	@Transactional
	public int expireDue() {
		int expired = 0;
		for (Long id : bookingRepository.findExpiredHoldIds(clock.instant())) {
			Booking booking = bookingRepository.findByIdForUpdate(id).orElse(null);
			if (booking == null || booking.getStatus() != Booking.Status.HELD
					|| booking.getHoldExpiresAt().isAfter(clock.instant())) {
				continue; // handled by another instance, or paid meanwhile
			}
			booking.setStatus(Booking.Status.EXPIRED);
			listingApi.release(booking.getUnitId());
			event(booking, "EXPIRED", Booking.Status.HELD, Booking.Status.EXPIRED, null, null, "Token not paid in time");
			notifications.notifyUser(booking.getBuyerUserId(), "Reservation " + booking.getBookingNo() + " expired",
					"The token for booking " + booking.getBookingNo() + " was not paid in time, so the unit was released. "
							+ "If it is still available you can book it again.",
					"MiniGaj: reservation " + booking.getBookingNo() + " expired (token not paid).", "BOOKING",
					booking.getBookingNo());
			expired++;
		}
		return expired;
	}

	@Transactional(readOnly = true)
	public BookingView get(UUID bookingId) {
		Booking booking = bookingRepository.findByUuid(bookingId).orElseThrow(BookingService::notFound);
		requireReach(booking, PermissionCodes.BOOKING_VIEW);
		return view(booking);
	}

	/** Bookings within BOOKING_VIEW scope (customers: their own; agents: attributed to them). */
	@Transactional(readOnly = true)
	public PageResponse<BookingView> list(Booking.Status status, Pageable pageable) {
		AccessScope scope = authorizationService.listScope(PermissionCodes.BOOKING_VIEW);
		Specification<Booking> spec = (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (status != null) {
				where.add(cb.equal(root.get("status"), status));
			}
			if (scope.scope() != PermissionScope.ALL) {
				List<Predicate> reach = new ArrayList<>();
				reach.add(cb.equal(root.get("buyerUserId"), scope.userId()));
				reach.add(cb.equal(root.get("agentUserId"), scope.userId()));
				if (scope.scope() == PermissionScope.TEAM && scope.teamId() != null) {
					reach.add(cb.equal(root.get("teamId"), scope.teamId()));
				}
				if (scope.scope() == PermissionScope.BRANCH && scope.branchId() != null) {
					reach.add(cb.equal(root.get("branchId"), scope.branchId()));
				}
				where.add(cb.or(reach.toArray(Predicate[]::new)));
			}
			return cb.and(where.toArray(Predicate[]::new));
		};
		return PageResponse.of(bookingRepository.findAll(spec, pageable), this::summaryView);
	}

	// ------------------------------------------------------------------
	// Helpers shared with BookingApiImpl
	// ------------------------------------------------------------------

	void requireReach(Booking booking, String permission) {
		authorizationService.requireScope(permission, booking::isReachedBy, "booking " + booking.getBookingNo());
	}

	void event(Booking booking, String type, Booking.Status from, Booking.Status to, BigDecimal amount, Long actor,
			String note) {
		BookingEvent event = new BookingEvent();
		event.setBookingId(booking.getId());
		event.setType(type);
		event.setFromStatus(from);
		event.setToStatus(to);
		event.setAmount(amount);
		event.setActorUserId(actor);
		event.setNote(note);
		event.setCreatedAt(clock.instant());
		eventRepository.save(event);
	}

	BookingView view(Booking b) {
		return view(b, true);
	}

	private BookingView summaryView(Booking b) {
		return view(b, false);
	}

	private BookingView view(Booking b, boolean withDetails) {
		UnitSnapshot unit = listingApi.unit(b.getUnitId());
		Location location = null;
		List<EventView> events = null;
		if (withDetails) {
			if (LOCATION_VISIBLE.contains(b.getStatus())) {
				PlotSnapshot plot = propertyApi.get(b.getPlotId());
				location = new Location(plot.plotCode(), plot.village(), plot.district(), plot.state(), plot.latitude(),
						plot.longitude());
			}
			events = eventRepository.findByBookingIdOrderByIdAsc(b.getId()).stream()
					.map(e -> new EventView(e.getType(), e.getFromStatus(), e.getToStatus(), e.getAmount(), e.getActorUserId(),
							e.getNote(), e.getCreatedAt()))
					.toList();
		}
		return new BookingView(b.getUuid(), b.getBookingNo(), b.getStatus(), unit.listingUuid(), unit.listingCode(),
				unit.title(), unit.unitId(), unit.unitNo(), unit.label(), unit.areaSqM(), b.getUnitPrice(), b.getTokenAmount(),
				b.getAmountPaid(), b.balanceDue(), b.getCurrency(), b.getBuyerUserId(), b.getAgentUserId(),
				b.getStatus() == Booking.Status.HELD ? b.getHoldExpiresAt() : null, b.getBookedAt(), b.getPaidAt(),
				b.getRegisteredAt(), b.getRegistryNumber(), b.getRegistryDate(), b.getCancelReason(), location, events,
				b.getCreatedAt());
	}

	/** Agent code typed at booking, else the agent who onboarded the buyer. */
	private Long attributedAgent(Long buyerId, String agentCode) {
		if (agentCode != null && !agentCode.isBlank()) {
			return agentRepository.findByAgentCode(agentCode.trim().toUpperCase())
					.filter(a -> a.getStatus() == AgentProfile.Status.ACTIVE)
					.map(AgentProfile::getUserId)
					.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Unknown agent code"));
		}
		return customerProfileRepository.findById(buyerId)
				.map(p -> p.getOnboardedByUserId())
				.filter(id -> agentRepository.findById(id).filter(a -> a.getStatus() == AgentProfile.Status.ACTIVE).isPresent())
				.orElse(null);
	}

	Instant now() {
		return clock.instant();
	}

	static Long callerId() {
		return CurrentUser.get().map(AuthenticatedUser::userId).orElse(null);
	}

	static ApiException notFound() {
		return new ApiException(ErrorCode.NOT_FOUND, "Booking not found");
	}
}
