package com.miniGaj.com.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.support.BusinessIntegrationTest;

/** Phase 15: publishing verified plots, public search, favorites, inquiries as leads. */
class ListingIntegrationTest extends BusinessIntegrationTest {

	private String john;
	private String admin;

	@BeforeEach
	void people() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		john = accessToken(customerLogin("john@example.com", PASSWORD));
		createBackOfficeUser("admin@company.com", "ADMIN", false);
		admin = accessToken(backOfficeLogin("admin@company.com", PASSWORD));
	}

	@Test
	void verifiedPlotsArePublishedAndFoundByAnyone() throws Exception {
		String plot = verifiedPlot(john, null, admin, "Sanganer");
		String created = postJsonAuthed(admin, "/api/v1/listings", Map.of("plotId", plot, "saleMode", "SHARED",
				"title", "Gated plots in Sanganer", "units", List.of(
						Map.of("areaSqM", 50, "price", 900000), Map.of("areaSqM", 50, "price", 950000),
						Map.of("areaSqM", 60, "price", 1100000))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.listing.status").value("DRAFT"))
				.andReturn().getResponse().getContentAsString();
		String listing = JsonPath.read(created, "$.data.listing.id");

		mvc.perform(get("/api/v1/listings/{id}", listing)).andExpect(status().isNotFound()); // drafts are not public
		authed(post("/api/v1/listings/{id}/publish", listing), admin).andExpect(status().isOk());
		authed(get("/api/v1/plots/{id}", plot), john).andExpect(jsonPath("$.data.summary.status").value("LISTED"));

		// Anonymous visitors search by words, type, price and map radius.
		mvc.perform(get("/api/v1/listings").param("q", "sanganer gated"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].priceFrom").value(900000))
				.andExpect(jsonPath("$.data.content[0].unitsAvailable").value(3))
				.andExpect(jsonPath("$.data.content[0].sellerUserId").doesNotExist());
		mvc.perform(get("/api/v1/listings").param("plotType", "COMMERCIAL")).andExpect(jsonPath("$.data.totalElements").value(0));
		mvc.perform(get("/api/v1/listings").param("maxPrice", "800000")).andExpect(jsonPath("$.data.totalElements").value(0));
		mvc.perform(get("/api/v1/listings").param("lat", "26.9124").param("lng", "75.7873").param("radiusKm", "25"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].distanceKm").isNumber());
		mvc.perform(get("/api/v1/listings").param("lat", "28.6139").param("lng", "77.2090").param("radiusKm", "25"))
				.andExpect(jsonPath("$.data.totalElements").value(0)); // Delhi

		// The exact location stays private until a booking (about 1 km precision).
		mvc.perform(get("/api/v1/listings/{id}", listing))
				.andExpect(jsonPath("$.data.approxLatitude").value(26.82))
				.andExpect(jsonPath("$.data.units.length()").value(3));
		Number media = JsonPath.read(mvc.perform(get("/api/v1/listings/{id}", listing)).andReturn().getResponse()
				.getContentAsString(), "$.data.coverMediaId");
		mvc.perform(get("/api/v1/listings/{id}/media/{m}", listing, media.longValue()))
				.andExpect(status().isOk()).andExpect(header().string("Content-Type", "image/jpeg"));
		mvc.perform(get("/api/v1/listings").param("sort", "drop table")).andExpect(status().isBadRequest());
	}

	@Test
	void listingRulesAreEnforced() throws Exception {
		String plot = verifiedPlot(john, null, admin, "Sanganer");
		// Units cannot cover more land than the plot has (167.23 sq m).
		postJsonAuthed(admin, "/api/v1/listings", Map.of("plotId", plot, "saleMode", "SHARED", "title", "Too big",
				"units", List.of(Map.of("areaSqM", 100, "price", 1), Map.of("areaSqM", 100, "price", 1))))
				.andExpect(status().isBadRequest());
		// Customers cannot publish, not even their own plot.
		postJsonAuthed(john, "/api/v1/listings", Map.of("plotId", plot, "saleMode", "WHOLE", "title", "Mine",
				"price", 3600000)).andExpect(status().isForbidden());

		String listing = publishedListing(admin, plot, 3600000);
		postJsonAuthed(admin, "/api/v1/listings", Map.of("plotId", plot, "saleMode", "WHOLE", "title", "Again",
				"price", 1)).andExpect(status().isConflict());

		authed(post("/api/v1/listings/{id}/close", listing), admin).andExpect(status().isOk());
		authed(get("/api/v1/plots/{id}", plot), john).andExpect(jsonPath("$.data.summary.status").value("VERIFIED"));
		mvc.perform(get("/api/v1/listings").param("q", "Sanganer")).andExpect(jsonPath("$.data.totalElements").value(0));
	}

	@Test
	void interestReachesTheAgentWhoBroughtThePlot() throws Exception {
		createBackOfficeUser("agent@company.com", "SALES_AGENT", false);
		createBackOfficeUser("agent2@company.com", "SALES_AGENT", false);
		String agent = accessToken(backOfficeLogin("agent@company.com", PASSWORD));
		String agent2 = accessToken(backOfficeLogin("agent2@company.com", PASSWORD));
		registerVerified("seller@example.com", PASSWORD);
		String plot = verifiedPlot(agent, userIdOf("seller@example.com"), admin, "Bagru");
		String listing = publishedListing(admin, plot, 2500000);

		authed(put("/api/v1/me/favorites/{id}", listing), john).andExpect(status().isOk());
		authed(put("/api/v1/me/favorites/{id}", listing), john).andExpect(status().isOk()); // idempotent
		authed(get("/api/v1/me/favorites"), john).andExpect(jsonPath("$.data.length()").value(1));
		authed(delete("/api/v1/me/favorites/{id}", listing), john).andExpect(status().isOk());
		authed(get("/api/v1/me/favorites"), john).andExpect(jsonPath("$.data.length()").value(0));

		postJsonAuthed(john, "/api/v1/listings/{id}/inquiries", Map.of("message", "Is the road paved?"), listing)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.assignedToUserId").value(userIdOf("agent@company.com").intValue()));
		authed(get("/api/v1/me/inquiries"), john).andExpect(jsonPath("$.data.content.length()").value(1));

		String leads = authed(get("/api/v1/inquiries"), agent).andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].customerName").value("John Doe"))
				.andReturn().getResponse().getContentAsString();
		authed(get("/api/v1/inquiries"), agent2).andExpect(jsonPath("$.data.content.length()").value(0));
		Number lead = JsonPath.read(leads, "$.data.content[0].id");
		authed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/inquiries/{id}", lead.longValue())
				.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CONTACTED\"}"), agent)
				.andExpect(jsonPath("$.data.status").value("CONTACTED"));
		authed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/inquiries/{id}", lead.longValue())
				.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CLOSED\"}"), agent2)
				.andExpect(status().isForbidden());
		assertThat(countRows("outbox_events where event_type = 'NOTIFY_USER'")).isPositive();
	}
}
