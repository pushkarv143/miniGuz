package com.miniGaj.com.payment.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.miniGaj.com.payment.domain.Commission;
import com.miniGaj.com.payment.domain.Payment;
import com.miniGaj.com.payment.domain.Refund;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class PaymentDtos {

	private PaymentDtos() {
	}

	public record PayRequest(@NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal amount) {
	}

	/** How money reached the branch. */
	public enum CounterMethod {
		CASH, CHEQUE, DEMAND_DRAFT, NEFT_RTGS, UPI, CARD_POS
	}

	/** Staff record money received at the office; it applies to the booking at once. */
	public record CounterPaymentRequest(
			@NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal amount,
			@NotNull CounterMethod method,
			@Schema(description = "Receipt / cheque / UTR number") @NotBlank @Size(max = 60) String reference) {
	}

	/** What the client needs to open the provider's checkout. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record PaymentView(UUID id, String paymentNo, UUID bookingId, BigDecimal amount, String currency,
			Payment.Status status, String provider, String providerOrderId, String checkoutKey, String failureReason,
			Instant capturedAt, Instant createdAt,
			@Schema(description = "Counter payments: METHOD:receipt / cheque / UTR number") String reference) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record RefundView(Long id, String paymentNo,
			@Schema(description = "Public id of the booking (as in PaymentView)") UUID bookingId, String bookingNo,
			BigDecimal amount, Refund.Status status, String reason, Long requestedBy, Long decidedBy, Instant decidedAt,
			Instant createdAt) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record CommissionView(Long id,
			@Schema(description = "Internal booking id; use bookingUuid for the booking APIs") Long bookingId,
			UUID bookingUuid, String bookingNo, Long agentUserId, int level, BigDecimal baseAmount,
			BigDecimal ratePercent, BigDecimal amount, Commission.Status status, Long approvedBy, Instant approvedAt,
			Long paidBy, Instant paidAt, String payoutReference, Instant createdAt) {
	}

	public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
	}

	public record PayoutRequest(@NotBlank @Size(max = 100) String payoutReference) {
	}
}
