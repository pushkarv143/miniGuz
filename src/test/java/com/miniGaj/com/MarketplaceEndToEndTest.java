package com.miniGaj.com;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.common.outbox.OutboxDispatcher;
import com.miniGaj.com.iam.mail.EmailMessage;
import com.miniGaj.com.payment.gateway.FakePaymentGateway;
import com.miniGaj.com.support.BusinessIntegrationTest;

/**
 * One business day across every module, through the HTTP API only:
 * agents -> seller (phone OTP, agent code) -> plot KYC + verification -> shared
 * listing -> public search -> buyer (referred by a friend) -> booking -> payment
 * webhook -> registry -> settlement, commissions, referral reward -> portfolio,
 * valuation, resale -> property care with an inspection -> bonus campaign.
 */
class MarketplaceEndToEndTest extends BusinessIntegrationTest {

	@Autowired private OutboxDispatcher outbox;
	@Autowired private FakePaymentGateway gateway;

	@Test
	void aPlotIsListedSoldPaidSettledAndLookedAfter() throws Exception {
		// --- The company and its agents ------------------------------------------
		createBackOfficeUser("admin@company.com", "ADMIN", false);
		String admin = accessToken(backOfficeLogin("admin@company.com", PASSWORD));
		createBackOfficeUser("root@company.com", "SUPER_ADMIN", false);
		String root = accessToken(backOfficeLogin("root@company.com", PASSWORD));
		Long ravi = agent(admin, "ravi@agents.com", null);
		Long sita = agent(admin, "sita@agents.com", ravi);
		String sitaToken = accessToken(backOfficeLogin("sita@agents.com", PASSWORD));
		String sitaCode = JsonPath.read(authed(get("/api/v1/agents/me"), sitaToken).andReturn().getResponse()
				.getContentAsString(), "$.data.agentCode");

		// --- A seller signs up with her phone, using Sita's agent code -------------
		String challenge = sendOtp("9876543210");
		String verified = verifyOtp(challenge, sms.lastCode("+919876543210")).andReturn().getResponse().getContentAsString();
		Map<String, Object> signup = new HashMap<>(Map.of("signupToken", JsonPath.read(verified, "$.data.signupToken"),
				"firstName", "Kamla", "acceptTerms", true, "referralCode", sitaCode, "channel", "APP"));
		String seller = accessToken(postJson("/api/v1/auth/otp/register", signup).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString());
		Long sellerId = userRepository.findByPhoneAndPhoneVerifiedAtIsNotNullAndDeletedAtIsNull("+919876543210")
				.orElseThrow().getId();
		authed(get("/api/v1/admin/customers/{id}", sellerId), sitaToken).andExpect(status().isOk()); // attributed to Sita

		// --- Her plot is verified and listed in two units --------------------------
		String plot = verifiedPlot(seller, null, admin, "Sanganer");
		String listing = postListing(admin, plot);
		mvc.perform(get("/api/v1/listings").param("q", "Sanganer").param("maxPrice", "1500000"))
				.andExpect(jsonPath("$.data.totalElements").value(1));

		// --- Mary invites John; John finds the plot and books it ------------------
		registerVerified("mary@example.com", PASSWORD);
		String mary = accessToken(customerLogin("mary@example.com", PASSWORD));
		String maryCode = JsonPath.read(authed(get("/api/v1/me/referral"), mary).andReturn().getResponse()
				.getContentAsString(), "$.data.code");
		Map<String, Object> john = registration("john@example.com", PASSWORD);
		john.put("referralCode", maryCode);
		postJson("/api/v1/auth/customer/register", john).andExpect(status().isCreated());
		verifyEmailOf("john@example.com");
		String johnToken = accessToken(customerLogin("john@example.com", PASSWORD));

		authed(put("/api/v1/me/favorites/{id}", listing), johnToken).andExpect(status().isOk());
		postJsonAuthed(johnToken, "/api/v1/listings/{id}/inquiries", Map.of("message", "Can I visit on Sunday?"), listing)
				.andExpect(status().isCreated());
		String booking = JsonPath.read(postJsonAuthed(johnToken, "/api/v1/bookings", Map.of("listingId", listing,
				"unitId", unitId(listing, 0), "agentCode", sitaCode)).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString(), "$.data.id");

		// --- He pays the token through the provider, then the balance ----------------
		String order = JsonPath.read(authed(post("/api/v1/bookings/{id}/payments", booking)
				.contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "john-token-1")
				.content("{\"amount\": 90000}"), johnToken).andExpect(status().isCreated()).andReturn().getResponse()
				.getContentAsString(), "$.data.providerOrderId");
		String event = jsonMapper.writeValueAsString(Map.of("id", "evt-" + UUID.randomUUID(), "type", "CAPTURED",
				"orderId", order, "paymentId", "pay_1", "amount", "90000.00"));
		mvc.perform(post("/api/v1/payments/webhooks/fake").contentType(MediaType.APPLICATION_JSON).content(event)
				.header("X-Webhook-Signature", gateway.sign(event))).andExpect(status().isOk());
		String balance = JsonPath.read(authed(post("/api/v1/bookings/{id}/payments", booking)
				.contentType(MediaType.APPLICATION_JSON).content("{\"amount\": 810000}"), johnToken)
				.andReturn().getResponse().getContentAsString(), "$.data.id");
		authed(post("/api/v1/payments/{id}/simulate-capture", balance), johnToken)
				.andExpect(jsonPath("$.data.status").value("SUCCEEDED"));
		authed(get("/api/v1/bookings/{id}", booking), johnToken).andExpect(jsonPath("$.data.status").value("PAID"));

		// --- The sale is registered; money, commissions and rewards follow --------
		postJsonAuthed(admin, "/api/v1/bookings/{id}/registry", Map.of("registryNumber", "JAI/2026/7781",
				"registryDate", LocalDate.now().toString()), booking).andExpect(status().isOk());
		outbox.drain();

		authed(get("/api/v1/me/rewards"), mary)
				.andExpect(jsonPath("$.data.availableBalance").value(1000))
				.andExpect(jsonPath("$.data.rewards[0].type").value("REFERRAL"));
		assertThat(countRows("referrals where status = 'REWARDED'")).isEqualTo(1);
		authed(get("/api/v1/commissions"), sitaToken).andExpect(jsonPath("$.data.content[0].amount").value(18000)); // 2%
		authed(get("/api/v1/commissions"), admin).andExpect(jsonPath("$.data.totalElements").value(2)); // + Ravi 0.5%
		assertThat(jdbc.queryForObject("select sum(debit) - sum(credit) from mg_spe_test.ledger_entries", BigDecimal.class))
				.isEqualByComparingTo("0");
		authed(get("/api/v1/plots/{id}", plot), seller).andExpect(jsonPath("$.data.summary.status").value("LISTED"));

		// --- John's portfolio, a new valuation, and a resale request ----------------
		authed(get("/api/v1/me/portfolio"), johnToken)
				.andExpect(jsonPath("$.data.holdings").value(1))
				.andExpect(jsonPath("$.data.invested").value(900000))
				.andExpect(jsonPath("$.data.gain").value(0));
		postJsonAuthed(admin, "/api/v1/portfolio/valuations", Map.of("plotId", plot, "value", 4000000,
				"valuedOn", LocalDate.now().toString(), "source", "MARKET_SURVEY")).andExpect(status().isCreated());
		String portfolio = authed(get("/api/v1/me/portfolio"), johnToken).andReturn().getResponse().getContentAsString();
		assertThat(new BigDecimal(JsonPath.read(portfolio, "$.data.gain").toString())).isPositive();
		postJsonAuthed(johnToken, "/api/v1/me/portfolio/{id}/resale", Map.of("askingPrice", 1300000), booking)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.bookingUuid").value(booking));
		authed(get("/api/v1/portfolio/resale-requests"), admin).andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].bookingUuid").value(booking))
				.andExpect(jsonPath("$.data[0].bookingNo").exists());

		// --- Property care: requested by John, inspected by Sita -------------------
		String contract = JsonPath.read(postJsonAuthed(johnToken, "/api/v1/care/contracts", Map.of("plotId", plot,
				"plan", "STANDARD")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
				"$.data.id");
		postJsonAuthed(johnToken, "/api/v1/care/contracts/{id}/activate", Map.of("inspectorUserId", sita,
				"startDate", LocalDate.now().toString()), contract).andExpect(status().isForbidden());
		postJsonAuthed(admin, "/api/v1/care/contracts/{id}/activate", Map.of("inspectorUserId", sita,
				"startDate", LocalDate.now().toString()), contract).andExpect(jsonPath("$.data.status").value("ACTIVE"));
		String inspection = jsonMapper.writeValueAsString(Map.of("inspectedOn", LocalDate.now().toString(),
				"boundaryIntact", true, "encroachmentFound", true, "remarks", "A shed was built on the north corner."));
		multipartAuthed(multipart("/api/v1/care/contracts/{id}/inspections", contract)
				.file(new MockMultipartFile("data", "", "application/json", inspection.getBytes()))
				.file(new MockMultipartFile("photo", "site.jpg", "image/jpeg", JPEG)), sitaToken)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.inspections[0].encroachmentFound").value(true))
				.andExpect(jsonPath("$.data.inspections[0].hasPhoto").value(true));
		authed(get("/api/v1/care/contracts/{id}", contract), mary).andExpect(status().isForbidden());
		outbox.drain();
		assertThat(emails.sentTo("john@example.com", EmailMessage.Kind.NOTIFICATION))
				.anySatisfy(m -> assertThat(m.subject()).isEqualTo("Attention needed on your plot"));

		// --- A festive bonus for John ------------------------------------------------
		Number campaign = JsonPath.read(postJsonAuthed(admin, "/api/v1/rewards/campaigns", Map.of("name", "Diwali bonus",
				"category", "festive", "amount", 500, "startsOn", LocalDate.now().minusDays(1).toString(),
				"endsOn", LocalDate.now().plusDays(10).toString())).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString(), "$.data.id");
		Long johnId = userIdOf("john@example.com");
		postJsonAuthed(admin, "/api/v1/rewards/grants", Map.of("campaignId", campaign.longValue(), "userId", johnId))
				.andExpect(status().isCreated());
		postJsonAuthed(admin, "/api/v1/rewards/grants", Map.of("campaignId", campaign.longValue(), "userId", johnId))
				.andExpect(status().isConflict());
		authed(get("/api/v1/me/rewards"), johnToken).andExpect(jsonPath("$.data.availableBalance").value(500));

		// --- Operations: everything above left a consistent trail --------------------
		outbox.drain();
		assertThat(countRows("outbox_events where status <> 'DONE'")).isZero(); // nothing pending, nothing DEAD
		assertThat(countRows("audit_logs where action = 'PLOT_STATUS_CHANGED'")).isPositive();
		mvc.perform(get("/actuator/health")).andExpect(jsonPath("$.status").value("UP"));
		mvc.perform(post("/plot/v1/online-registration/x").contentType(MediaType.APPLICATION_JSON).content("[]"))
				.andExpect(status().isGone());
		assertThat(root).isNotNull();
	}

	private Long agent(String admin, String email, Long sponsor) throws Exception {
		Map<String, Object> body = new HashMap<>(Map.of("firstName", email.substring(0, email.indexOf('@')), "email", email));
		if (sponsor != null) {
			body.put("sponsorUserId", sponsor);
		}
		String created = postJsonAuthed(admin, "/api/v1/agents", body).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		postJson("/api/v1/auth/invitation/accept", Map.of("token", emails.lastToken(email, EmailMessage.Kind.INVITATION),
				"password", PASSWORD)).andExpect(status().isOk());
		return ((Number) JsonPath.read(created, "$.data.userId")).longValue();
	}

	private String postListing(String admin, String plot) throws Exception {
		String created = postJsonAuthed(admin, "/api/v1/listings", Map.of("plotId", plot, "saleMode", "SHARED",
				"title", "Two plots in Sanganer", "tokenPercent", 10, "units", List.of(
						Map.of("label", "East half", "areaSqM", 80, "price", 900000),
						Map.of("label", "West half", "areaSqM", 80, "price", 950000))))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String listing = JsonPath.read(created, "$.data.listing.id");
		authed(post("/api/v1/listings/{id}/publish", listing), admin).andExpect(status().isOk());
		return listing;
	}
}
