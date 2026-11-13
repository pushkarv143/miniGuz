package com.miniGaj.com.payment.gateway;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stand-in provider for development and tests ({@code payment.provider=fake}). It
 * behaves like a real one where it matters: orders have provider ids, and webhooks
 * must carry an HMAC-SHA256 signature of the raw body made with the webhook secret.
 *
 * <pre>
 * POST /api/v1/payments/webhooks/fake
 * X-Webhook-Signature: hex(HMAC_SHA256(secret, body))
 * {"id":"evt_1","type":"CAPTURED","orderId":"fake_order_..","paymentId":"fake_pay_..","amount":"100000.00"}
 * </pre>
 */
@Component
@ConditionalOnProperty(name = "payment.provider", havingValue = "fake", matchIfMissing = true)
public class FakePaymentGateway implements PaymentGateway {

	private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
	};

	private final byte[] secret;
	private final JsonMapper jsonMapper;

	public FakePaymentGateway(@Value("${payment.webhook-secret:dev-only-webhook-secret}") String secret,
			JsonMapper jsonMapper) {
		this.secret = secret.getBytes(StandardCharsets.UTF_8);
		this.jsonMapper = jsonMapper;
	}

	@Override
	public String name() {
		return "fake";
	}

	@Override
	public Order createOrder(String receipt, BigDecimal amount, String currency) {
		return new Order("fake_order_" + UUID.randomUUID().toString().replace("-", ""), "fake_checkout_key");
	}

	@Override
	public boolean verifySignature(String rawBody, String signature) {
		if (signature == null) {
			return false;
		}
		return MessageDigest.isEqual(sign(rawBody).getBytes(StandardCharsets.UTF_8),
				signature.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
	}

	@Override
	public WebhookEvent parse(String rawBody) {
		Map<String, Object> event = jsonMapper.readValue(rawBody, MAP);
		Object amount = event.get("amount");
		return new WebhookEvent(str(event.get("id")), str(event.get("type")), str(event.get("orderId")),
				str(event.get("paymentId")), amount == null ? null : new BigDecimal(amount.toString()),
				str(event.get("failureReason")));
	}

	@Override
	public String refund(String providerPaymentId, BigDecimal amount) {
		return "fake_refund_" + UUID.randomUUID().toString().replace("-", "");
	}

	/** hex(HMAC-SHA256(secret, body)) - what a provider puts in the signature header. */
	public String sign(String rawBody) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret, "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(rawBody.getBytes(StandardCharsets.UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String str(Object value) {
		return value == null ? null : value.toString();
	}
}
