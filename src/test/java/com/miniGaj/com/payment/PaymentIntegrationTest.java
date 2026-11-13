package com.miniGaj.com.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.common.outbox.OutboxDispatcher;
import com.miniGaj.com.iam.mail.EmailMessage;
import com.miniGaj.com.payment.gateway.FakePaymentGateway;
import com.miniGaj.com.support.BusinessIntegrationTest;

/**
 * Phase 17: online payments through a signed provider webhook, idempotency, automatic
 * and approved refunds, sale settlement, agent + sponsor commissions, balanced ledger.
 */
class PaymentIntegrationTest extends BusinessIntegrationTest {

	private static final long PRICE = 1_000_000;

	@Autowired private FakePaymentGateway gateway;
	@Autowired private OutboxDispatcher outbox;

	private String admin;
	private String superAdmin;
	private String buyer;
	private String listing;

	@BeforeEach
	void marketplace() throws Exception {
		createBackOfficeUser("admin@company.com", "ADMIN", false);
		admin = accessToken(backOfficeLogin("admin@company.com", PASSWORD));
		createBackOfficeUser("root@company.com", "SUPER_ADMIN", false);
		superAdmin = accessToken(backOfficeLogin("root@company.com", PASSWORD));
		registerVerified("seller@example.com", PASSWORD);
		registerVerified("buyer@example.com", PASSWORD);
		buyer = accessToken(customerLogin("buyer@example.com", PASSWORD));
	}

	@Test
	void aSaleFromBookingToCommissionPayout() throws Exception {
		// Agent network: Ravi sponsors Sita; Sita brings the plot.
		Long ravi = agent("ravi@agents.com", null);
		Long sita = agent("sita@agents.com", ravi);
		String sitaToken = accessToken(backOfficeLogin("sita@agents.com", PASSWORD));
		String plot = verifiedPlot(sitaToken, userIdOf("seller@example.com"), admin, "Sanganer");
		listing = publishedListing(admin, plot, PRICE);
		String booking = book();

		// Token payment; a retried request with the same key returns the same payment.
		String first = pay(booking, 100000, "key-1").andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("CREATED"))
				.andExpect(jsonPath("$.data.providerOrderId").exists())
				.andReturn().getResponse().getContentAsString();
		String retry = pay(booking, 100000, "key-1").andReturn().getResponse().getContentAsString();
		assertThat((String) JsonPath.read(retry, "$.data.id")).isEqualTo(JsonPath.read(first, "$.data.id"));
		assertThat(countRows("payments")).isEqualTo(1);

		String order = JsonPath.read(first, "$.data.providerOrderId");
		webhook(captured("evt-1", order, "100000.00"), true).andExpect(status().isForbidden()); // bad signature
		webhook(captured("evt-1", order, "100000.00"), false).andExpect(status().isOk());
		webhook(captured("evt-1", order, "100000.00"), false).andExpect(status().isOk()); // duplicate, ignored
		authed(get("/api/v1/bookings/{id}", booking), buyer)
				.andExpect(jsonPath("$.data.status").value("BOOKED"))
				.andExpect(jsonPath("$.data.amountPaid").value(100000));

		// Balance through the development simulator, then the registry.
		String balance = pay(booking, 900000, "key-2").andReturn().getResponse().getContentAsString();
		authed(post("/api/v1/payments/{id}/simulate-capture", (String) JsonPath.read(balance, "$.data.id")), buyer)
				.andExpect(jsonPath("$.data.status").value("SUCCEEDED"));
		postJsonAuthed(admin, "/api/v1/bookings/{id}/registry", Map.of("registryNumber", "REG/1",
				"registryDate", LocalDate.now().toString()), booking).andExpect(status().isOk());
		outbox.drain();

		// Settlement: seller gets the price minus 1% fee; Sita 2%, Ravi 0.5% override.
		Map<String, BigDecimal> balances = balances();
		assertThat(balances.get("SELLER_PAYABLE")).isEqualByComparingTo("990000.00");
		assertThat(balances.get("PLATFORM_REVENUE")).isEqualByComparingTo("10000.00");
		assertThat(balances.get("BUYER_ADVANCES")).isEqualByComparingTo("0");
		assertThat(balances.get("COMMISSION_PAYABLE")).isEqualByComparingTo("25000.00");
		assertLedgerBalances();

		String sitaCommissions = authed(get("/api/v1/commissions"), sitaToken)
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].amount").value(20000))
				.andExpect(jsonPath("$.data.content[0].bookingUuid").value(booking))
				.andExpect(jsonPath("$.data.content[0].bookingNo").exists())
				.andReturn().getResponse().getContentAsString();
		Number commission = JsonPath.read(sitaCommissions, "$.data.content[0].id");
		authed(post("/api/v1/commissions/{id}/approve", commission.longValue()), sitaToken).andExpect(status().isForbidden());
		authed(post("/api/v1/commissions/{id}/approve", commission.longValue()), admin).andExpect(status().isOk());
		postJsonAuthed(admin, "/api/v1/commissions/{id}/pay", Map.of("payoutReference", "NEFT-1"), commission.longValue())
				.andExpect(status().isForbidden()); // the approver cannot also pay
		postJsonAuthed(superAdmin, "/api/v1/commissions/{id}/pay", Map.of("payoutReference", "NEFT-1"), commission.longValue())
				.andExpect(jsonPath("$.data.status").value("PAID"));
		assertThat(balances().get("COMMISSION_PAYABLE")).isEqualByComparingTo("5000.00");
		assertThat(balances().get("BANK")).isEqualByComparingTo("-20000.00");
		assertLedgerBalances();
		outbox.drain();
		assertThat(emails.sentTo("sita@agents.com", EmailMessage.Kind.NOTIFICATION))
				.anySatisfy(m -> assertThat(m.subject()).contains("Commission paid"));
		assertThat(sita).isNotNull();
	}

	@Test
	void moneyArrivingAfterTheReservationEndedIsRefundedAutomatically() throws Exception {
		listing = publishedListing(admin, verifiedPlot(accessToken(customerLogin("seller@example.com", PASSWORD)), null,
				admin, "Bagru"), PRICE);
		String booking = book();
		String order = JsonPath.read(pay(booking, 100000, null).andReturn().getResponse().getContentAsString(),
				"$.data.providerOrderId");
		jdbc.update("update mg_spe_test.bookings set hold_expires_at = now() - interval '1 minute'");

		webhook(captured("evt-late", order, "100000.00"), false).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select status from mg_spe_test.payments", String.class)).isEqualTo("REFUNDED");
		assertThat(countRows("refunds where status = 'PROCESSED' and requested_by is null")).isEqualTo(1);
		assertThat(balances().get("GATEWAY_CLEARING")).isEqualByComparingTo("0");
		assertLedgerBalances();
	}

	@Test
	void refundsOfCancelledBookingsNeedApproval() throws Exception {
		listing = publishedListing(admin, verifiedPlot(accessToken(customerLogin("seller@example.com", PASSWORD)), null,
				admin, "Chomu"), PRICE);
		String booking = book();
		String payment = JsonPath.read(pay(booking, 100000, null).andReturn().getResponse().getContentAsString(), "$.data.id");
		authed(post("/api/v1/payments/{id}/simulate-capture", payment), buyer).andExpect(status().isOk());
		postJsonAuthed(buyer, "/api/v1/bookings/{id}/cancel", Map.of("reason", "Family reasons"), booking)
				.andExpect(status().isOk());
		outbox.drain();

		String pending = authed(get("/api/v1/refunds/pending"), admin).andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].bookingId").value(booking))
				.andReturn().getResponse().getContentAsString();
		Number refund = JsonPath.read(pending, "$.data[0].id");
		authed(post("/api/v1/refunds/{id}/approve", refund.longValue()), buyer).andExpect(status().isForbidden());
		authed(post("/api/v1/refunds/{id}/approve", refund.longValue()), admin)
				.andExpect(jsonPath("$.data.status").value("PROCESSED"));
		authed(get("/api/v1/bookings/{id}", booking), buyer).andExpect(jsonPath("$.data.amountPaid").value(0));
		assertLedgerBalances();
	}

	@Test
	void paymentsAreValidated() throws Exception {
		listing = publishedListing(admin, verifiedPlot(accessToken(customerLogin("seller@example.com", PASSWORD)), null,
				admin, "Dudu"), PRICE);
		String booking = book();
		pay(booking, 5000, null).andExpect(status().isBadRequest()); // below the token
		registerVerified("other@example.com", PASSWORD);
		postJsonAuthed(accessToken(customerLogin("other@example.com", PASSWORD)), "/api/v1/bookings/{id}/payments",
				Map.of("amount", 100000), booking).andExpect(status().isForbidden());

		// A capture for a different amount than the order is never applied.
		String order = JsonPath.read(pay(booking, 100000, null).andReturn().getResponse().getContentAsString(),
				"$.data.providerOrderId");
		webhook(captured("evt-x", order, "1.00"), false).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("select status from mg_spe_test.payments", String.class)).isEqualTo("FAILED");
		authed(get("/api/v1/bookings/{id}", booking), buyer).andExpect(jsonPath("$.data.status").value("HELD"));
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private Long agent(String email, Long sponsor) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("firstName", email.substring(0, email.indexOf('@')));
		body.put("email", email);
		if (sponsor != null) {
			body.put("sponsorUserId", sponsor);
		}
		String created = postJsonAuthed(admin, "/api/v1/agents", body).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		postJson("/api/v1/auth/invitation/accept", Map.of("token", emails.lastToken(email, EmailMessage.Kind.INVITATION),
				"password", PASSWORD)).andExpect(status().isOk());
		return ((Number) JsonPath.read(created, "$.data.userId")).longValue();
	}

	private String book() throws Exception {
		return JsonPath.read(postJsonAuthed(buyer, "/api/v1/bookings", Map.of("listingId", listing,
				"unitId", unitId(listing, 0))).andExpect(status().isCreated()).andReturn().getResponse()
				.getContentAsString(), "$.data.id");
	}

	private ResultActions pay(String booking, long amount, String key) throws Exception {
		var request = post("/api/v1/bookings/{id}/payments", booking).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("amount", amount)));
		if (key != null) {
			request.header("Idempotency-Key", key);
		}
		return authed(request, buyer);
	}

	private String captured(String eventId, String orderId, String amount) throws Exception {
		return jsonMapper.writeValueAsString(Map.of("id", eventId, "type", "CAPTURED", "orderId", orderId,
				"paymentId", "pay_" + UUID.randomUUID(), "amount", amount));
	}

	private ResultActions webhook(String body, boolean tamper) throws Exception {
		String signature = gateway.sign(body);
		return mvc.perform(post("/api/v1/payments/webhooks/fake").contentType(MediaType.APPLICATION_JSON).content(body)
				.header("X-Webhook-Signature", tamper ? signature.replace('a', 'b').replace('1', '2') : signature));
	}

	private Map<String, BigDecimal> balances() throws Exception {
		String body = authed(get("/api/v1/ledger/balances"), admin).andReturn().getResponse().getContentAsString();
		List<Map<String, Object>> rows = JsonPath.read(body, "$.data");
		Map<String, BigDecimal> result = new HashMap<>();
		rows.forEach(r -> result.put((String) r.get("account"), new BigDecimal(r.get("balance").toString())));
		return result;
	}

	private void assertLedgerBalances() {
		Map<String, Object> totals = jdbc.queryForMap("select coalesce(sum(debit), 0) d, coalesce(sum(credit), 0) c"
				+ " from mg_spe_test.ledger_entries");
		assertThat((BigDecimal) totals.get("d")).isEqualByComparingTo((BigDecimal) totals.get("c"));
		assertThat(jdbc.queryForObject("select count(*) from (select journal_id from mg_spe_test.ledger_entries"
				+ " group by journal_id having sum(debit) <> sum(credit)) j", Long.class)).isZero();
	}
}
