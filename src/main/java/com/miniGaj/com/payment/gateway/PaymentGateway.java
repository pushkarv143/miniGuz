package com.miniGaj.com.payment.gateway;

import java.math.BigDecimal;

/**
 * A payment provider (Razorpay, Cashfree, PayU...). The platform never sees card or
 * UPI details: the client pays on the provider's checkout using {@link Order#orderId()},
 * and the provider confirms through a signed webhook.
 */
public interface PaymentGateway {

	String name();

	/** Creates the provider-side order the customer pays. */
	Order createOrder(String receipt, BigDecimal amount, String currency);

	/** Checks the webhook signature over the raw body (constant time). */
	boolean verifySignature(String rawBody, String signature);

	/** Parses a verified webhook body. */
	WebhookEvent parse(String rawBody);

	/** Returns money for a captured payment. */
	String refund(String providerPaymentId, BigDecimal amount);

	record Order(String orderId, String checkoutKey) {
	}

	/**
	 * @param type CAPTURED or FAILED (others are ignored)
	 */
	record WebhookEvent(String eventId, String type, String orderId, String paymentId, BigDecimal amount,
			String failureReason) {
	}
}
