package com.miniGaj.com.payment.gateway;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;

/**
 * Money received at a branch counter (cash, cheque, demand draft, NEFT / RTGS, UPI, card
 * machine). Staff record it; there is no provider, no checkout and no webhook. A refund
 * of such a payment is paid back by finance outside the system and only recorded here.
 */
@Component
public class CounterPaymentGateway implements PaymentGateway {

	public static final String NAME = "counter";

	@Override
	public String name() {
		return NAME;
	}

	@Override
	public Order createOrder(String receipt, BigDecimal amount, String currency) {
		return new Order("ctr_" + UUID.randomUUID().toString().replace("-", ""), null);
	}

	@Override
	public boolean verifySignature(String rawBody, String signature) {
		return false; // counter payments never arrive by webhook
	}

	@Override
	public WebhookEvent parse(String rawBody) {
		throw new ApiException(ErrorCode.MALFORMED_REQUEST, "Counter payments have no webhooks");
	}

	@Override
	public String refund(String providerPaymentId, BigDecimal amount) {
		return "manual_" + UUID.randomUUID().toString().replace("-", "");
	}
}
