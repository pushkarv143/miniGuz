package com.miniGaj.com;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.iam.mail.EmailMessage;
import com.miniGaj.com.support.BusinessIntegrationTest;

/**
 * The office desk: an agent finds a walk-in customer, logs the lead, books a unit for them,
 * and the money is taken at the counter.
 */
class OfficeOperationsIntegrationTest extends BusinessIntegrationTest {

	private String admin;
	private String agent;
	private Long agentId;
	private String otherAgent;
	private String listing;

	@BeforeEach
	void office() throws Exception {
		createBackOfficeUser("admin@company.com", "ADMIN", false);
		admin = accessToken(backOfficeLogin("admin@company.com", PASSWORD));
		agentId = agent("ravi@agents.com");
		agent = accessToken(backOfficeLogin("ravi@agents.com", PASSWORD));
		agent("sita@agents.com");
		otherAgent = accessToken(backOfficeLogin("sita@agents.com", PASSWORD));
		registerVerified("seller@example.com", PASSWORD);
		String seller = accessToken(customerLogin("seller@example.com", PASSWORD));
		listing = publishedListing(admin, verifiedPlot(seller, null, admin, "Sanganer"), 1000000, 1200000);
	}

	@Test
	void anAgentServesAWalkInCustomerEndToEnd() throws Exception {
		// Onboard the walk-in; they show up in the agent's customer list (and nobody else's).
		Long customer = ((Number) JsonPath.read(postJsonAuthed(agent, "/api/v1/customers",
				Map.of("firstName", "Kamla", "lastName", "Devi", "phone", "9876543210"))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data.userId")).longValue();
		authed(get("/api/v1/admin/customers").param("search", "kamla"), agent)
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].userId").value(customer))
				.andExpect(jsonPath("$.data.content[0].onboardedByUserId").value(agentId));
		authed(get("/api/v1/admin/customers").param("search", "43210"), agent)
				.andExpect(jsonPath("$.data.content.length()").value(1));
		authed(get("/api/v1/admin/customers").param("search", "kamla"), otherAgent)
				.andExpect(jsonPath("$.data.content.length()").value(0));
		authed(get("/api/v1/admin/customers"), admin).andExpect(jsonPath("$.data.totalElements").value(2));

		// The lead is the agent's.
		postJsonAuthed(agent, "/api/v1/inquiries", Map.of("listingId", listing, "customerUserId", customer,
				"message", "Walked in, wants the east plot")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.assignedToUserId").value(agentId))
				.andExpect(jsonPath("$.data.customerName").value("Kamla Devi"));
		authed(get("/api/v1/inquiries"), agent).andExpect(jsonPath("$.data.content.length()").value(1));
		authed(get("/api/v1/inquiries"), otherAgent).andExpect(jsonPath("$.data.content.length()").value(0));

		// Staff must say who they book for; the agent earns the sale.
		postJsonAuthed(agent, "/api/v1/bookings", Map.of("listingId", listing, "unitId", unitId(listing, 0)))
				.andExpect(status().isBadRequest());
		String booked = postJsonAuthed(agent, "/api/v1/bookings", Map.of("listingId", listing, "unitId",
				unitId(listing, 0), "customerUserId", customer)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("HELD"))
				.andExpect(jsonPath("$.data.buyerUserId").value(customer))
				.andExpect(jsonPath("$.data.agentUserId").value(agentId))
				.andReturn().getResponse().getContentAsString();
		String booking = JsonPath.read(booked, "$.data.id");
		authed(get("/api/v1/bookings/{id}", booking), otherAgent).andExpect(status().isForbidden());

		// Money at the counter: agents cannot take it, finance (here: admin) can; a double click records it once.
		counter(agent, booking, 100000, "R-1").andExpect(status().isForbidden());
		String first = counter(admin, booking, 100000, "R-1").andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("SUCCEEDED"))
				.andExpect(jsonPath("$.data.provider").value("counter"))
				.andReturn().getResponse().getContentAsString();
		counter(admin, booking, 100000, "R-1")
				.andExpect(jsonPath("$.data.paymentNo").value((String) JsonPath.read(first, "$.data.paymentNo")));
		authed(get("/api/v1/bookings/{id}", booking), agent).andExpect(jsonPath("$.data.status").value("BOOKED"));
		counter(admin, booking, 2000000, "R-2").andExpect(status().isBadRequest()); // more than the balance
		counter(admin, booking, 900000, "R-3").andExpect(status().isCreated());
		authed(get("/api/v1/bookings/{id}", booking), agent).andExpect(jsonPath("$.data.status").value("PAID"));
		authed(get("/api/v1/ledger/balances"), admin)
				.andExpect(jsonPath("$.data[?(@.account == 'BANK')].balance").value(1000000.0));

		// The office sees who is who.
		authed(get("/api/v1/admin/directory/names").param("ids", agentId + "," + customer), agent)
				.andExpect(jsonPath("$.data.length()").value(2));
		authed(get("/api/v1/admin/directory/staff").param("permission", "LEAD_VIEW"), admin)
				.andExpect(jsonPath("$.data[?(@.id == " + agentId + ")]").exists());
	}

	@Test
	void customersCannotBookForOthersOrRecordCounterMoney() throws Exception {
		registerVerified("buyer@example.com", PASSWORD);
		String buyer = accessToken(customerLogin("buyer@example.com", PASSWORD));
		postJsonAuthed(buyer, "/api/v1/bookings", Map.of("listingId", listing, "unitId", unitId(listing, 0),
				"customerUserId", userIdOf("seller@example.com"))).andExpect(status().isForbidden());
		String booking = JsonPath.read(postJsonAuthed(buyer, "/api/v1/bookings", Map.of("listingId", listing,
				"unitId", unitId(listing, 0))).andReturn().getResponse().getContentAsString(), "$.data.id");
		counter(buyer, booking, 100000, "R-9").andExpect(status().isForbidden());
		authed(get("/api/v1/admin/customers"), buyer).andExpect(status().isForbidden());
	}

	private org.springframework.test.web.servlet.ResultActions counter(String token, String booking, long amount,
			String reference) throws Exception {
		return authed(post("/api/v1/bookings/{id}/payments/counter", booking).contentType(MediaType.APPLICATION_JSON)
				.header("Idempotency-Key", "counter-" + reference)
				.content(jsonMapper.writeValueAsString(Map.of("amount", amount, "method", "CASH", "reference", reference))),
				token);
	}

	private Long agent(String email) throws Exception {
		String created = postJsonAuthed(admin, "/api/v1/agents", Map.of("firstName", email.substring(0, email.indexOf('@')),
				"email", email)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		postJson("/api/v1/auth/invitation/accept", Map.of("token", emails.lastToken(email, EmailMessage.Kind.INVITATION),
				"password", PASSWORD)).andExpect(status().isOk());
		return ((Number) JsonPath.read(created, "$.data.userId")).longValue();
	}
}
