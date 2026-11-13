package com.miniGaj.com.payment.web;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.common.idempotency.IdempotencyService;
import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.api.PageRequests;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;
import com.miniGaj.com.payment.domain.Commission;
import com.miniGaj.com.payment.domain.Payment;
import com.miniGaj.com.payment.domain.Refund;
import com.miniGaj.com.payment.service.CommissionService;
import com.miniGaj.com.payment.service.LedgerService;
import com.miniGaj.com.payment.service.PaymentService;
import com.miniGaj.com.payment.service.RefundService;
import com.miniGaj.com.payment.web.PaymentDtos.CommissionView;
import com.miniGaj.com.payment.web.PaymentDtos.CounterPaymentRequest;
import com.miniGaj.com.payment.web.PaymentDtos.PayRequest;
import com.miniGaj.com.payment.web.PaymentDtos.PaymentView;
import com.miniGaj.com.payment.web.PaymentDtos.PayoutRequest;
import com.miniGaj.com.payment.web.PaymentDtos.ReasonRequest;
import com.miniGaj.com.payment.web.PaymentDtos.RefundView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Payments", description = "Online payments, refunds, agent commissions and the ledger")
public class PaymentController {

	/** Provider webhooks authenticate with their HMAC signature, not a user token. */
	public static final List<String> WEBHOOK_PATHS = List.of("/api/v1/payments/webhooks/*");

	private final PaymentService paymentService;
	private final RefundService refundService;
	private final CommissionService commissionService;
	private final LedgerService ledgerService;

	// --- Paying -----------------------------------------------------------------

	@Operation(summary = "Pay for a booking", description = "Creates a provider order; the first payment must cover the "
			+ "token. Send an Idempotency-Key header: a retried request returns the same payment.")
	@RequirePermission(PermissionCodes.PAYMENT_CREATE)
	@PostMapping("/bookings/{bookingId}/payments")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PaymentView> pay(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable UUID bookingId, @Valid @RequestBody PayRequest request,
			@RequestHeader(name = IdempotencyService.HEADER, required = false) String idempotencyKey) {
		return ApiResponse.ok("Complete the payment on the checkout",
				paymentService.initiate(caller, bookingId, request.amount(), idempotencyKey));
	}

	@Operation(summary = "Record a payment received at the office", description = "Staff (PAYMENT_CREATE within reach of "
			+ "the booking): cash, cheque, DD, NEFT/RTGS, UPI or card machine. Applied to the booking at once; the first "
			+ "payment must cover the token. Send an Idempotency-Key header so a double click records it once.")
	@RequirePermission(PermissionCodes.PAYMENT_CREATE)
	@PostMapping("/bookings/{bookingId}/payments/counter")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PaymentView> payAtCounter(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable UUID bookingId, @Valid @RequestBody CounterPaymentRequest request,
			@RequestHeader(name = IdempotencyService.HEADER, required = false) String idempotencyKey) {
		return ApiResponse.ok("Payment recorded", paymentService.recordAtCounter(caller, bookingId, request.amount(),
				request.method(), request.reference(), idempotencyKey));
	}

	@Operation(summary = "Payments of a booking")
	@RequirePermission(PermissionCodes.PAYMENT_VIEW)
	@GetMapping("/bookings/{bookingId}/payments")
	public ApiResponse<List<PaymentView>> bookingPayments(@PathVariable UUID bookingId) {
		return ApiResponse.ok(paymentService.forBooking(bookingId));
	}

	@Operation(summary = "List payments", description = "Within PAYMENT_VIEW scope (customers: their own).")
	@RequirePermission(PermissionCodes.PAYMENT_VIEW)
	@GetMapping("/payments")
	public ApiResponse<PageResponse<PaymentView>> list(@RequestParam(required = false) Payment.Status status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(paymentService.list(status,
				PageRequests.of(page, size, null, Map.of(), Sort.by(Sort.Direction.DESC, "createdAt"))));
	}

	@Operation(summary = "Get a payment")
	@RequirePermission(PermissionCodes.PAYMENT_VIEW)
	@GetMapping("/payments/{paymentId}")
	public ApiResponse<PaymentView> get(@PathVariable UUID paymentId) {
		return ApiResponse.ok(paymentService.get(paymentId));
	}

	@Operation(summary = "Simulate the provider capture (development only)",
			description = "Available with payment.provider=fake and payment.simulation-enabled=true.")
	@RequirePermission(PermissionCodes.PAYMENT_CREATE)
	@PostMapping("/payments/{paymentId}/simulate-capture")
	public ApiResponse<PaymentView> simulate(@PathVariable UUID paymentId) {
		return ApiResponse.ok(paymentService.simulateCapture(paymentId));
	}

	@Operation(summary = "Provider webhook", description = "Signed by the provider (X-Webhook-Signature); repeated events "
			+ "are acknowledged and ignored.")
	@PreAuthorize("permitAll()")
	@PostMapping(value = "/payments/webhooks/{provider}", consumes = "application/json")
	public ApiResponse<Void> webhook(@PathVariable String provider, @RequestBody String rawBody,
			@RequestHeader(name = "X-Webhook-Signature", required = false) String signature) {
		paymentService.handleWebhook(provider, rawBody, signature);
		return ApiResponse.message("ok");
	}

	// --- Refunds ----------------------------------------------------------------

	@Operation(summary = "Refunds waiting for approval")
	@RequirePermission(PermissionCodes.PAYMENT_REFUND)
	@GetMapping("/refunds/pending")
	public ApiResponse<List<RefundView>> pendingRefunds() {
		return ApiResponse.ok(refundService.pending());
	}

	@Operation(summary = "Refund history", description = "Newest first, within the wider of the caller's PAYMENT_REFUND "
			+ "and PAYMENT_VIEW scopes (customers: refunds of their own payments).")
	@PreAuthorize("@authz.hasAny('PAYMENT_REFUND', 'PAYMENT_VIEW')")
	@GetMapping("/refunds")
	public ApiResponse<PageResponse<RefundView>> refunds(@RequestParam(required = false) Refund.Status status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(refundService.list(status,
				PageRequests.of(page, size, null, Map.of(), Sort.by(Sort.Direction.DESC, "createdAt"))));
	}

	@Operation(summary = "Refunds of a booking", description = "Status of the money going back to the buyer of a "
			+ "cancelled booking (PAYMENT_VIEW reaching the booking: the buyer, their agent, the branch).")
	@RequirePermission(PermissionCodes.PAYMENT_VIEW)
	@GetMapping("/bookings/{bookingId}/refunds")
	public ApiResponse<List<RefundView>> bookingRefunds(@PathVariable UUID bookingId) {
		return ApiResponse.ok(refundService.forBooking(bookingId));
	}

	@Operation(summary = "Approve and execute a refund", description = "Not by the person who requested it.")
	@RequirePermission(PermissionCodes.PAYMENT_REFUND)
	@PostMapping("/refunds/{refundId}/approve")
	public ApiResponse<RefundView> approveRefund(@PathVariable Long refundId) {
		return ApiResponse.ok("Refunded", refundService.approve(refundId));
	}

	@Operation(summary = "Reject a refund")
	@RequirePermission(PermissionCodes.PAYMENT_REFUND)
	@PostMapping("/refunds/{refundId}/reject")
	public ApiResponse<RefundView> rejectRefund(@PathVariable Long refundId, @Valid @RequestBody ReasonRequest request) {
		return ApiResponse.ok(refundService.reject(refundId, request.reason()));
	}

	// --- Commissions ------------------------------------------------------------

	@Operation(summary = "List commissions", description = "Agents: their own; managers: their team / branch.")
	@RequirePermission(PermissionCodes.COMMISSION_VIEW)
	@GetMapping("/commissions")
	public ApiResponse<PageResponse<CommissionView>> commissions(@RequestParam(required = false) Commission.Status status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(commissionService.list(status,
				PageRequests.of(page, size, null, Map.of(), Sort.by(Sort.Direction.DESC, "createdAt"))));
	}

	@Operation(summary = "Approve a commission")
	@RequirePermission(PermissionCodes.COMMISSION_APPROVE)
	@PostMapping("/commissions/{commissionId}/approve")
	public ApiResponse<CommissionView> approveCommission(@PathVariable Long commissionId) {
		return ApiResponse.ok(commissionService.approve(commissionId));
	}

	@Operation(summary = "Record a commission payout", description = "By someone other than the approver.")
	@RequirePermission(PermissionCodes.COMMISSION_PAY)
	@PostMapping("/commissions/{commissionId}/pay")
	public ApiResponse<CommissionView> payCommission(@PathVariable Long commissionId,
			@Valid @RequestBody PayoutRequest request) {
		return ApiResponse.ok(commissionService.pay(commissionId, request.payoutReference()));
	}

	// --- Ledger ----------------------------------------------------------------

	@Operation(summary = "Ledger balances", description = "Totals per account; debits always equal credits.")
	@RequirePermission(PermissionCodes.REPORT_VIEW)
	@GetMapping("/ledger/balances")
	public ApiResponse<List<LedgerService.AccountBalance>> balances() {
		return ApiResponse.ok(ledgerService.balances());
	}
}
