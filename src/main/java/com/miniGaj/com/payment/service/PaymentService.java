package com.miniGaj.com.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.booking.api.BookingApi;
import com.miniGaj.com.booking.api.BookingApi.BookingSnapshot;
import com.miniGaj.com.common.db.Sequences;
import com.miniGaj.com.common.idempotency.IdempotencyService;
import com.miniGaj.com.common.outbox.OutboxService;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.party.service.ConsentService;
import com.miniGaj.com.payment.domain.Payment;
import com.miniGaj.com.payment.domain.PaymentRepository;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.payment.gateway.CounterPaymentGateway;
import com.miniGaj.com.payment.gateway.FakePaymentGateway;
import com.miniGaj.com.payment.gateway.PaymentGateway;
import com.miniGaj.com.payment.web.PaymentDtos.CounterMethod;
import com.miniGaj.com.payment.web.PaymentDtos.PaymentView;

import jakarta.persistence.criteria.Predicate;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * Online payments for bookings.
 * <pre>
 *   POST /bookings/{id}/payments  (Idempotency-Key)  -> CREATED + provider order
 *   customer pays on the provider checkout
 *   provider -> POST /payments/webhooks/{provider} (signed, de-duplicated)
 *        CAPTURED -> SUCCEEDED, booking updated, ledger posted
 *                    (or UNAPPLIED + automatic refund when the booking can no longer take it)
 *        FAILED   -> FAILED
 * </pre>
 */
@Slf4j
@Service
public class PaymentService {

	public static final String EVENT_PAYMENT_SUCCEEDED = "PAYMENT_SUCCEEDED";
	private static final DateTimeFormatter YEAR = DateTimeFormatter.ofPattern("yy").withZone(ZoneOffset.UTC);

	private final PaymentRepository paymentRepository;
	private final BookingApi bookingApi;
	private final Map<String, PaymentGateway> gateways;
	private final String activeProvider;
	private final boolean simulationEnabled;
	private final IdempotencyService idempotency;
	private final LedgerService ledger;
	private final RefundService refundService;
	private final OutboxService outbox;
	private final AuthorizationService authorizationService;
	private final ConsentService consentService;
	private final Sequences sequences;
	private final JdbcTemplate jdbc;
	private final JsonMapper jsonMapper;
	private final Clock clock;
	private final String webhookTable;

	public PaymentService(PaymentRepository paymentRepository, BookingApi bookingApi, List<PaymentGateway> gateways,
			@Value("${payment.provider:fake}") String activeProvider,
			@Value("${payment.simulation-enabled:false}") boolean simulationEnabled, IdempotencyService idempotency,
			LedgerService ledger, RefundService refundService, OutboxService outbox,
			AuthorizationService authorizationService, ConsentService consentService, Sequences sequences,
			JdbcTemplate jdbc, JsonMapper jsonMapper,
			Clock clock, @Value("${spring.jpa.properties.hibernate.default_schema:}") String schema) {
		this.paymentRepository = paymentRepository;
		this.bookingApi = bookingApi;
		this.gateways = gateways.stream().collect(Collectors.toMap(PaymentGateway::name, Function.identity()));
		this.activeProvider = activeProvider;
		this.simulationEnabled = simulationEnabled;
		this.idempotency = idempotency;
		this.ledger = ledger;
		this.refundService = refundService;
		this.outbox = outbox;
		this.authorizationService = authorizationService;
		this.consentService = consentService;
		this.sequences = sequences;
		this.jdbc = jdbc;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
		this.webhookTable = (schema == null || schema.isBlank() ? "" : schema.trim() + ".") + "payment_webhook_events";
	}

	/** The buyer starts paying; retried requests with the same Idempotency-Key return the same payment. */
	@Transactional
	public PaymentView initiate(AuthenticatedUser caller, UUID bookingId, BigDecimal amount, String idempotencyKey) {
		BookingSnapshot booking = bookingApi.requireReach(bookingId, PermissionCodes.PAYMENT_CREATE);
		if (!booking.buyerUserId().equals(caller.userId())) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "Only the buyer pays online for a booking");
		}
		consentService.requireRequiredAccepted(caller.userId());
		return idempotency.run(caller.userId(), idempotencyKey, "pay:" + bookingId + ":" + amount.stripTrailingZeros(),
				PaymentView.class, () -> {
					bookingApi.validatePayment(booking.id(), amount);
					PaymentGateway gateway = gateway(activeProvider);
					String paymentNo = "PAY-" + YEAR.format(clock.instant()) + "-"
							+ String.format("%06d", sequences.next("payment_no_seq"));
					PaymentGateway.Order order = gateway.createOrder(paymentNo, amount, booking.currency());
					Payment payment = new Payment();
					payment.setPaymentNo(paymentNo);
					payment.setBookingId(booking.id());
					payment.setPayerUserId(caller.userId());
					payment.setAgentUserId(booking.agentUserId());
					payment.setTeamId(booking.teamId());
					payment.setBranchId(booking.branchId());
					payment.setAmount(amount);
					payment.setCurrency(booking.currency());
					payment.setProvider(gateway.name());
					payment.setProviderOrderId(order.orderId());
					payment = paymentRepository.saveAndFlush(payment);
					return view(payment, booking.uuid(), order.checkoutKey());
				});
	}

	/**
	 * Staff record money received at a branch counter. It is captured at once: the booking
	 * is updated, the ledger posted (to BANK, not the gateway) and the payer is the buyer.
	 */
	@Transactional
	public PaymentView recordAtCounter(AuthenticatedUser caller, UUID bookingId, BigDecimal amount, CounterMethod method,
			String reference, String idempotencyKey) {
		if (caller.userType() != UserType.BACK_OFFICE) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "Counter payments are recorded by our staff");
		}
		BookingSnapshot booking = bookingApi.requireReach(bookingId, PermissionCodes.PAYMENT_CREATE);
		String ref = reference.trim();
		return idempotency.run(caller.userId(), idempotencyKey,
				"counter:" + bookingId + ":" + amount.stripTrailingZeros() + ":" + method + ":" + ref, PaymentView.class, () -> {
					bookingApi.validatePayment(booking.id(), amount);
					PaymentGateway gateway = gateway(CounterPaymentGateway.NAME);
					String paymentNo = "PAY-" + YEAR.format(clock.instant()) + "-"
							+ String.format("%06d", sequences.next("payment_no_seq"));
					Payment payment = new Payment();
					payment.setPaymentNo(paymentNo);
					payment.setBookingId(booking.id());
					payment.setPayerUserId(booking.buyerUserId());
					payment.setAgentUserId(booking.agentUserId());
					payment.setTeamId(booking.teamId());
					payment.setBranchId(booking.branchId());
					payment.setAmount(amount);
					payment.setCurrency(booking.currency());
					payment.setProvider(gateway.name());
					payment.setProviderOrderId(gateway.createOrder(paymentNo, amount, booking.currency()).orderId());
					payment.setProviderPaymentId(method + ":" + ref);
					payment.setCapturedAt(clock.instant());
					payment = paymentRepository.saveAndFlush(payment);
					ledger.journal("Payment " + paymentNo + " received at the counter (" + method + ")",
							new LedgerService.Refs(booking.id(), payment.getId(), null))
							.debit(LedgerService.BANK, amount)
							.credit(LedgerService.BUYER_ADVANCES, amount)
							.post();
					bookingApi.applyPayment(booking.id(), amount, payment.getId());
					payment.setStatus(Payment.Status.SUCCEEDED);
					outbox.publish(EVENT_PAYMENT_SUCCEEDED, "PAYMENT", payment.getId(), Map.of("paymentId", payment.getId(),
							"bookingId", payment.getBookingId(), "payerUserId", payment.getPayerUserId(),
							"amount", payment.getAmount().toPlainString()));
					return view(payment, booking.uuid(), null);
				});
	}

	/**
	 * Provider webhook. Unsigned or wrongly signed bodies are rejected; a repeated event
	 * id is acknowledged without doing anything again.
	 */
	@Transactional
	public void handleWebhook(String provider, String rawBody, String signature) {
		PaymentGateway gateway = gateway(provider);
		if (!gateway.verifySignature(rawBody, signature)) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "Invalid webhook signature");
		}
		PaymentGateway.WebhookEvent event = gateway.parse(rawBody);
		if (event.eventId() == null || event.orderId() == null) {
			throw new ApiException(ErrorCode.MALFORMED_REQUEST, "Webhook without event id / order id");
		}
		int inserted = jdbc.update("insert into " + webhookTable + " (provider, event_id) values (?, ?) on conflict do nothing",
				provider, event.eventId());
		if (inserted == 0) {
			log.info("Webhook {} {} already processed", provider, event.eventId());
			return;
		}
		Payment payment = paymentRepository.findByOrderForUpdate(provider, event.orderId()).orElse(null);
		if (payment == null) {
			log.warn("Webhook {} for unknown order {}", event.eventId(), event.orderId());
			return;
		}
		if (payment.getStatus() != Payment.Status.CREATED) {
			return; // already captured / failed: providers may send several events for one payment
		}
		switch (event.type()) {
			case "CAPTURED" -> captured(payment, event);
			case "FAILED" -> {
				payment.setStatus(Payment.Status.FAILED);
				payment.setFailureReason(event.failureReason() == null ? "Payment failed" : event.failureReason());
			}
			default -> log.info("Ignoring webhook type {}", event.type());
		}
	}

	private void captured(Payment payment, PaymentGateway.WebhookEvent event) {
		if (event.amount() == null || event.amount().compareTo(payment.getAmount()) != 0) {
			// Never trust a different amount than the order was made for.
			payment.setStatus(Payment.Status.FAILED);
			payment.setFailureReason("Captured amount " + event.amount() + " does not match " + payment.getAmount());
			log.error("Payment {} captured with a mismatching amount", payment.getPaymentNo());
			return;
		}
		payment.setProviderPaymentId(event.paymentId());
		payment.setCapturedAt(clock.instant());
		LedgerService.Refs refs = new LedgerService.Refs(payment.getBookingId(), payment.getId(), null);
		ledger.journal("Payment " + payment.getPaymentNo() + " received", refs)
				.debit(LedgerService.GATEWAY_CLEARING, payment.getAmount())
				.credit(LedgerService.BUYER_ADVANCES, payment.getAmount())
				.post();
		Optional<BookingSnapshot> applied = bookingApi.tryApplyPayment(payment.getBookingId(), payment.getAmount(),
				payment.getId());
		if (applied.isPresent()) {
			payment.setStatus(Payment.Status.SUCCEEDED);
			outbox.publish(EVENT_PAYMENT_SUCCEEDED, "PAYMENT", payment.getId(), Map.of("paymentId", payment.getId(),
					"bookingId", payment.getBookingId(), "payerUserId", payment.getPayerUserId(),
					"amount", payment.getAmount().toPlainString()));
		} else {
			// The money arrived after the reservation ended (or similar): give it back automatically.
			payment.setStatus(Payment.Status.UNAPPLIED);
			refundService.refundAutomatically(payment, "Payment arrived after the booking could no longer take it");
		}
	}

	/**
	 * Development only ({@code payment.provider=fake}, {@code payment.simulation-enabled=true}):
	 * acts as the provider and sends a signed CAPTURED webhook for the payment.
	 */
	@Transactional
	public PaymentView simulateCapture(UUID paymentId) {
		if (!simulationEnabled || !(gateway(activeProvider) instanceof FakePaymentGateway fake)) {
			throw new ApiException(ErrorCode.FEATURE_UNAVAILABLE, "Payment simulation is disabled");
		}
		Payment payment = paymentRepository.findByUuid(paymentId).orElseThrow(PaymentService::notFound);
		authorizationService.requireScope(PermissionCodes.PAYMENT_CREATE, payment::isReachedBy, payment.getPaymentNo());
		String body = jsonMapper.writeValueAsString(Map.of("id", "evt_" + UUID.randomUUID(), "type", "CAPTURED",
				"orderId", payment.getProviderOrderId(), "paymentId", "fake_pay_" + payment.getUuid(),
				"amount", payment.getAmount().toPlainString()));
		handleWebhook(fake.name(), body, fake.sign(body));
		return view(paymentRepository.findById(payment.getId()).orElseThrow(), bookingApi.get(payment.getBookingId()).uuid(),
				null);
	}

	@Transactional(readOnly = true)
	public PaymentView get(UUID paymentId) {
		Payment payment = paymentRepository.findByUuid(paymentId).orElseThrow(PaymentService::notFound);
		authorizationService.requireScope(PermissionCodes.PAYMENT_VIEW, payment::isReachedBy, payment.getPaymentNo());
		return view(payment, bookingApi.get(payment.getBookingId()).uuid(), null);
	}

	@Transactional(readOnly = true)
	public List<PaymentView> forBooking(UUID bookingId) {
		BookingSnapshot booking = bookingApi.requireReach(bookingId, PermissionCodes.PAYMENT_VIEW);
		return paymentRepository.findByBookingIdOrderByCreatedAtAsc(booking.id()).stream()
				.map(p -> view(p, booking.uuid(), null)).toList();
	}

	/** Payments within PAYMENT_VIEW scope (customers: their own). */
	@Transactional(readOnly = true)
	public PageResponse<PaymentView> list(Payment.Status status, Pageable pageable) {
		AccessScope scope = authorizationService.listScope(PermissionCodes.PAYMENT_VIEW);
		Specification<Payment> spec = (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (status != null) {
				where.add(cb.equal(root.get("status"), status));
			}
			if (scope.scope() != PermissionScope.ALL) {
				List<Predicate> reach = new ArrayList<>();
				reach.add(cb.equal(root.get("payerUserId"), scope.userId()));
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
		return PageResponse.of(paymentRepository.findAll(spec, pageable),
				p -> view(p, bookingApi.get(p.getBookingId()).uuid(), null));
	}

	PaymentGateway gateway(String name) {
		PaymentGateway gateway = gateways.get(name);
		if (gateway == null) {
			throw new ApiException(ErrorCode.NOT_FOUND, "Unknown payment provider");
		}
		return gateway;
	}

	static PaymentView view(Payment p, UUID bookingId, String checkoutKey) {
		return new PaymentView(p.getUuid(), p.getPaymentNo(), bookingId, p.getAmount(), p.getCurrency(), p.getStatus(),
				p.getProvider(), p.getProviderOrderId(), checkoutKey, p.getFailureReason(), p.getCapturedAt(),
				p.getCreatedAt(), CounterPaymentGateway.NAME.equals(p.getProvider()) ? p.getProviderPaymentId() : null);
	}

	static ApiException notFound() {
		return new ApiException(ErrorCode.NOT_FOUND, "Payment not found");
	}
}
