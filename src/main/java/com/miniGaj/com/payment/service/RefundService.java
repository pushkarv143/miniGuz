package com.miniGaj.com.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.booking.api.BookingApi;
import com.miniGaj.com.booking.api.BookingApi.BookingSnapshot;
import com.miniGaj.com.common.outbox.OutboxHandler;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.CurrentUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.notification.NotificationService;
import com.miniGaj.com.payment.domain.Payment;
import com.miniGaj.com.payment.domain.PaymentRepository;
import com.miniGaj.com.payment.domain.Refund;
import com.miniGaj.com.payment.domain.RefundRepository;
import com.miniGaj.com.payment.gateway.CounterPaymentGateway;
import com.miniGaj.com.payment.gateway.PaymentGateway;
import com.miniGaj.com.payment.web.PaymentDtos.RefundView;

import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

/**
 * Money back to buyers. Payments that arrive too late are refunded at once by the
 * system; refunds of cancelled bookings are requested by the system and approved
 * (then executed) by finance - one person cannot both ask for and approve a refund.
 */
@Service
public class RefundService implements OutboxHandler {

	private final RefundRepository refundRepository;
	private final PaymentRepository paymentRepository;
	private final BookingApi bookingApi;
	private final Map<String, PaymentGateway> gateways;
	private final LedgerService ledger;
	private final AuthorizationService authorizationService;
	private final NotificationService notifications;
	private final Clock clock;

	public RefundService(RefundRepository refundRepository, PaymentRepository paymentRepository, BookingApi bookingApi,
			List<PaymentGateway> gateways, LedgerService ledger, AuthorizationService authorizationService,
			NotificationService notifications, Clock clock) {
		this.refundRepository = refundRepository;
		this.paymentRepository = paymentRepository;
		this.bookingApi = bookingApi;
		this.gateways = gateways.stream().collect(Collectors.toMap(PaymentGateway::name, Function.identity()));
		this.ledger = ledger;
		this.authorizationService = authorizationService;
		this.notifications = notifications;
		this.clock = clock;
	}

	// --- Requested by the booking module (outbox) -----------------------------

	@Override
	public String eventType() {
		return BookingApi.EVENT_CANCELLED_WITH_PAYMENTS;
	}

	/** A booking with money paid was cancelled: request a refund of each captured payment (idempotent). */
	@Override
	public void handle(Message message) {
		Long bookingId = message.number("bookingId");
		List<Long> alreadyRequested = refundRepository.findByBookingIdOrderByIdAsc(bookingId).stream()
				.filter(r -> r.getStatus() != Refund.Status.REJECTED).map(Refund::getPaymentId).toList();
		List<Payment> requested = new ArrayList<>();
		BigDecimal total = BigDecimal.ZERO;
		for (Payment payment : paymentRepository.findByBookingIdAndStatus(bookingId, Payment.Status.SUCCEEDED)) {
			if (alreadyRequested.contains(payment.getId())) {
				continue;
			}
			Refund refund = new Refund();
			refund.setPaymentId(payment.getId());
			refund.setBookingId(bookingId);
			refund.setAmount(payment.getAmount());
			refund.setReason("Booking cancelled");
			refund.setCreatedAt(clock.instant());
			refundRepository.save(refund);
			requested.add(payment);
			total = total.add(payment.getAmount());
		}
		if (!requested.isEmpty()) {
			notifyFinance(bookingApi.get(bookingId), requested.getFirst(), requested.size(), total);
		}
	}

	/**
	 * Tells the finance desk that refunds wait for them: the people whose PAYMENT_REFUND reaches
	 * the sale within its team / branch, or head office (ALL) when the branch has nobody.
	 */
	private void notifyFinance(BookingSnapshot booking, Payment payment, int count, BigDecimal total) {
		List<AccessScope> holders = authorizationService.activeStaffHolding(PermissionCodes.PAYMENT_REFUND).stream()
				.filter(payment::isReachedBy)
				.filter(s -> !s.userId().equals(payment.getPayerUserId()) && !s.userId().equals(payment.getAgentUserId()))
				.toList();
		List<AccessScope> local = holders.stream().filter(s -> s.scope() != PermissionScope.ALL).toList();
		for (AccessScope finance : local.isEmpty() ? holders : local) {
			notifications.notifyUser(finance.userId(), "Refund to approve: " + booking.bookingNo(),
					"Booking " + booking.bookingNo() + " (" + booking.listingTitle() + ") was cancelled with money paid. "
							+ count + " refund(s) of Rs " + plain(total) + " in total wait for approval in the office "
							+ "console (Refunds).",
					null, "BOOKING", booking.bookingNo());
		}
	}

	// --- Automatic -------------------------------------------------------------

	/** Late payment: refund immediately, in the caller's transaction. */
	@Transactional
	public void refundAutomatically(Payment payment, String reason) {
		Refund refund = new Refund();
		refund.setPaymentId(payment.getId());
		refund.setBookingId(payment.getBookingId());
		refund.setAmount(payment.getAmount());
		refund.setReason(reason);
		refund.setCreatedAt(clock.instant());
		refund = refundRepository.save(refund);
		execute(refund, payment, null, false);
	}

	// --- Finance decisions -------------------------------------------------------

	@Transactional
	public RefundView approve(Long refundId) {
		Refund refund = refundRepository.findByIdForUpdate(refundId)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Refund not found"));
		Payment payment = paymentRepository.findById(refund.getPaymentId()).orElseThrow();
		authorizationService.requireScope(PermissionCodes.PAYMENT_REFUND, payment::isReachedBy, "refund " + refundId);
		Long caller = CurrentUser.get().orElseThrow().userId();
		if (caller.equals(refund.getRequestedBy())) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "A refund is approved by someone other than who asked for it");
		}
		if (refund.getStatus() != Refund.Status.REQUESTED) {
			throw new ApiException(ErrorCode.CONFLICT, "The refund is already " + refund.getStatus());
		}
		execute(refund, payment, caller, true);
		return view(refund, payment);
	}

	@Transactional
	public RefundView reject(Long refundId, String reason) {
		Refund refund = refundRepository.findByIdForUpdate(refundId)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Refund not found"));
		Payment payment = paymentRepository.findById(refund.getPaymentId()).orElseThrow();
		authorizationService.requireScope(PermissionCodes.PAYMENT_REFUND, payment::isReachedBy, "refund " + refundId);
		if (refund.getStatus() != Refund.Status.REQUESTED) {
			throw new ApiException(ErrorCode.CONFLICT, "The refund is already " + refund.getStatus());
		}
		refund.setStatus(Refund.Status.REJECTED);
		refund.setReason(refund.getReason() + " | rejected: " + reason.trim());
		refund.setDecidedBy(CurrentUser.get().orElseThrow().userId());
		refund.setDecidedAt(clock.instant());
		notifications.notifyUser(payment.getPayerUserId(), "Refund of Rs " + plain(refund.getAmount()) + " not approved",
				"The refund of Rs " + plain(refund.getAmount()) + " for payment " + payment.getPaymentNo()
						+ " was not approved: " + reason.trim() + "\nPlease contact us if you have questions.",
				"MiniGaj: refund of Rs " + plain(refund.getAmount()) + " not approved; see your email.", "PAYMENT",
				payment.getPaymentNo());
		return view(refund, payment);
	}

	/** Refunds waiting for a decision within the caller's PAYMENT_REFUND reach. */
	@Transactional(readOnly = true)
	public List<RefundView> pending() {
		return refundRepository.findByStatusOrderByCreatedAtAsc(Refund.Status.REQUESTED).stream()
				.map(r -> Map.entry(r, paymentRepository.findById(r.getPaymentId()).orElseThrow()))
				.filter(e -> authorizationService.scopeOf(CurrentUser.get().orElseThrow().userId(), PermissionCodes.PAYMENT_REFUND)
						.map(scope -> e.getValue().isReachedBy(scope)).orElse(false))
				.map(e -> view(e.getKey(), e.getValue()))
				.toList();
	}

	/**
	 * Refund history, newest first, within the wider of the caller's PAYMENT_REFUND and PAYMENT_VIEW
	 * scopes (customers: refunds of their own payments).
	 */
	@Transactional(readOnly = true)
	public PageResponse<RefundView> list(Refund.Status status, Pageable pageable) {
		Long caller = CurrentUser.get().orElseThrow().userId();
		AccessScope widest = Stream.of(PermissionCodes.PAYMENT_REFUND, PermissionCodes.PAYMENT_VIEW)
				.flatMap(code -> authorizationService.scopeOf(caller, code).stream())
				.max(Comparator.comparing(AccessScope::scope))
				.orElseGet(() -> authorizationService.listScope(PermissionCodes.PAYMENT_VIEW)); // audited 403
		Specification<Refund> spec = (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (status != null) {
				where.add(cb.equal(root.get("status"), status));
			}
			if (widest.scope() != PermissionScope.ALL) {
				Subquery<Long> reached = query.subquery(Long.class);
				Root<Payment> p = reached.from(Payment.class);
				List<Predicate> reach = new ArrayList<>();
				reach.add(cb.equal(p.get("payerUserId"), widest.userId()));
				reach.add(cb.equal(p.get("agentUserId"), widest.userId()));
				if (widest.scope() == PermissionScope.TEAM && widest.teamId() != null) {
					reach.add(cb.equal(p.get("teamId"), widest.teamId()));
				}
				if (widest.scope() == PermissionScope.BRANCH && widest.branchId() != null) {
					reach.add(cb.equal(p.get("branchId"), widest.branchId()));
				}
				reached.select(p.get("id")).where(cb.or(reach.toArray(Predicate[]::new)));
				where.add(root.get("paymentId").in(reached));
			}
			return cb.and(where.toArray(Predicate[]::new));
		};
		return PageResponse.of(refundRepository.findAll(spec, pageable),
				r -> view(r, paymentRepository.findById(r.getPaymentId()).orElseThrow()));
	}

	/** Refunds of one booking - the buyer's view of "where is my money" (PAYMENT_VIEW reaching the booking). */
	@Transactional(readOnly = true)
	public List<RefundView> forBooking(UUID bookingId) {
		BookingSnapshot booking = bookingApi.requireReach(bookingId, PermissionCodes.PAYMENT_VIEW);
		return refundRepository.findByBookingIdOrderByIdAsc(booking.id()).stream()
				.map(r -> view(r, paymentRepository.findById(r.getPaymentId()).orElseThrow(), booking))
				.toList();
	}

	private void execute(Refund refund, Payment payment, Long decidedBy, boolean appliedToBooking) {
		PaymentGateway gateway = gateways.get(payment.getProvider());
		refund.setProviderRefundId(gateway.refund(payment.getProviderPaymentId(), refund.getAmount()));
		refund.setStatus(Refund.Status.PROCESSED);
		refund.setDecidedBy(decidedBy);
		refund.setDecidedAt(clock.instant());
		payment.setStatus(Payment.Status.REFUNDED);
		if (appliedToBooking) {
			bookingApi.applyRefund(payment.getBookingId(), refund.getAmount());
		}
		ledger.journal("Refund of " + payment.getPaymentNo(), new LedgerService.Refs(payment.getBookingId(),
				payment.getId(), null))
				.debit(LedgerService.BUYER_ADVANCES, refund.getAmount())
				// Counter money went to the bank directly, so it is paid back from there.
				.credit(CounterPaymentGateway.NAME.equals(payment.getProvider()) ? LedgerService.BANK
						: LedgerService.GATEWAY_CLEARING, refund.getAmount())
				.post();
		notifications.notifyUser(payment.getPayerUserId(), "Refund of Rs " + plain(refund.getAmount()),
				"We refunded Rs " + plain(refund.getAmount()) + " for payment " + payment.getPaymentNo() + " ("
						+ refund.getReason() + "). It reaches your account in 5-7 working days.",
				"MiniGaj: refund of Rs " + plain(refund.getAmount()) + " initiated.", "PAYMENT", payment.getPaymentNo());
	}

	private RefundView view(Refund r, Payment p) {
		return view(r, p, bookingApi.get(r.getBookingId()));
	}

	private static RefundView view(Refund r, Payment p, BookingSnapshot booking) {
		return new RefundView(r.getId(), p.getPaymentNo(), booking.uuid(), booking.bookingNo(), r.getAmount(),
				r.getStatus(), r.getReason(), r.getRequestedBy(), r.getDecidedBy(), r.getDecidedAt(), r.getCreatedAt());
	}

	private static String plain(BigDecimal amount) {
		return amount.toPlainString();
	}
}
