package com.miniGaj.com;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.booking.service.BookingService;
import com.miniGaj.com.common.outbox.OutboxDispatcher;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.Branch;
import com.miniGaj.com.iam.entity.Team;
import com.miniGaj.com.iam.enums.PermissionEffect;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.mail.EmailMessage;
import com.miniGaj.com.iam.repository.BranchRepository;
import com.miniGaj.com.iam.repository.TeamRepository;
import com.miniGaj.com.support.BusinessIntegrationTest;

/**
 * What the office console needs from the backend: routing online plots to a branch, the
 * verification queue in submission order, booking references and refund history, lead
 * re-assignment by marketing, and the notifications around holds and refunds.
 */
class OfficeConsoleApiIntegrationTest extends BusinessIntegrationTest {

	private static final long PRICE = 1_000_000;

	@Autowired private BranchRepository branchRepository;
	@Autowired private TeamRepository teamRepository;
	@Autowired private OutboxDispatcher outbox;
	@Autowired private BookingService bookingService;

	private String admin;
	private String seller;
	private String buyer;
	private Branch jaipur;
	private Team jaipurSales;
	private Branch ajmer;

	@BeforeEach
	void office() throws Exception {
		createBackOfficeUser("admin@company.com", "ADMIN", false);
		admin = accessToken(backOfficeLogin("admin@company.com", PASSWORD));
		registerVerified("seller@example.com", PASSWORD);
		seller = accessToken(customerLogin("seller@example.com", PASSWORD));
		registerVerified("buyer@example.com", PASSWORD);
		buyer = accessToken(customerLogin("buyer@example.com", PASSWORD));
		jaipur = branch("JPR", "Jaipur");
		jaipurSales = team(jaipur, "Jaipur Sales");
		ajmer = branch("AJM", "Ajmer");
	}

	@Test
	void headOfficeRoutesOnlinePlotsToABranchAndListingsAndLeadsFollow() throws Exception {
		String jaipurReviewer = staffToken("pm.jaipur@company.com", "PROPERTY_MANAGER", jaipur, null);
		String plot = submittedPlot(seller, null, "Bagru");

		// Registered online, nobody's yet: only head office sees it, flagged as unrouted.
		authed(get("/api/v1/plots/review-queue"), jaipurReviewer).andExpect(jsonPath("$.data.content.length()").value(0));
		authed(get("/api/v1/plots").param("unrouted", "true"), admin)
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].kycSubmittedAt").exists())
				.andExpect(jsonPath("$.data.content[0].branchId").doesNotExist());

		// Branch staff cannot route; a team must belong to the branch.
		route(jaipurReviewer, plot, jaipur.getId(), null).andExpect(status().isForbidden());
		route(admin, plot, ajmer.getId(), jaipurSales.getId()).andExpect(status().isBadRequest());
		route(admin, plot, 999_999L, null).andExpect(status().isBadRequest());
		route(admin, plot, jaipur.getId(), jaipurSales.getId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.branchId").value(jaipur.getId()))
				.andExpect(jsonPath("$.data.teamId").value(jaipurSales.getId()));

		// Now it is in the Jaipur queue, in submission order.
		authed(get("/api/v1/plots/review-queue"), jaipurReviewer)
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].id").value(plot))
				.andExpect(jsonPath("$.data.content[0].kycSubmittedAt").exists())
				.andExpect(jsonPath("$.data.content[0].branchId").value(jaipur.getId()));
		authed(get("/api/v1/plots").param("unrouted", "true"), admin).andExpect(jsonPath("$.data.content.length()").value(0));

		// The branch verifies and lists it; the listing and its enquiries belong to the branch.
		verify(plot, jaipurReviewer);
		String listing = publishedListing(jaipurReviewer, plot, PRICE);
		postJsonAuthed(buyer, "/api/v1/listings/{id}/inquiries", Map.of("message", "Is the road paved?"), listing)
				.andExpect(status().isCreated());
		assertThat(jdbc.queryForObject("select branch_id from mg_spe_test.inquiries", Long.class)).isEqualTo(jaipur.getId());

		// Re-routed to Ajmer: the listing and the unassigned lead move along.
		route(admin, plot, ajmer.getId(), null).andExpect(status().isOk());
		outbox.drain();
		assertThat(jdbc.queryForMap("select team_id, branch_id from mg_spe_test.listings"))
				.containsEntry("branch_id", ajmer.getId()).containsEntry("team_id", null);
		assertThat(jdbc.queryForObject("select branch_id from mg_spe_test.inquiries", Long.class)).isEqualTo(ajmer.getId());
	}

	@Test
	void settingsAdministratorsMayRouteToo() throws Exception {
		AppUser manager = staff("pm.ajmer@company.com", "PROPERTY_MANAGER", ajmer, null);
		String token = accessToken(backOfficeLogin("pm.ajmer@company.com", PASSWORD));
		String plot = submittedPlot(seller, null, "Kishangarh");
		route(token, plot, ajmer.getId(), null).andExpect(status().isForbidden());
		addOverride(manager, "SETTINGS_UPDATE", PermissionEffect.ALLOW, PermissionScope.ALL);
		accessProfileService.evictAll();
		route(token, plot, ajmer.getId(), null).andExpect(status().isOk());
	}

	@Test
	void refundsAreTrackedAndTheRightPeopleAreTold() throws Exception {
		String finance = staffToken("finance.jaipur@company.com", "FINANCE_MANAGER", jaipur, null);
		String listing = routedListing(jaipur, "Chomu");
		String booking = book(buyer, listing);
		String payment = JsonPath.read(postJsonAuthed(buyer, "/api/v1/bookings/{id}/payments", Map.of("amount", 100000),
				booking).andReturn().getResponse().getContentAsString(), "$.data.id");
		authed(post("/api/v1/payments/{id}/simulate-capture", payment), buyer).andExpect(status().isOk());
		postJsonAuthed(buyer, "/api/v1/bookings/{id}/cancel", Map.of("reason", "Changed my mind"), booking)
				.andExpect(status().isOk());
		outbox.drain(); // requests the refund
		outbox.drain(); // delivers its notification

		// The Jaipur finance desk is told; head office is not bothered when the branch has someone.
		assertThat(emails.sentTo("finance.jaipur@company.com", EmailMessage.Kind.NOTIFICATION))
				.anySatisfy(m -> assertThat(m.subject()).startsWith("Refund to approve"));
		assertThat(emails.sentTo("admin@company.com", EmailMessage.Kind.NOTIFICATION))
				.noneSatisfy(m -> assertThat(m.subject()).startsWith("Refund to approve"));

		// History for finance (with the booking's public id and number), the buyer's own view.
		authed(get("/api/v1/refunds"), finance)
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].bookingId").value(booking))
				.andExpect(jsonPath("$.data.content[0].bookingNo").exists())
				.andExpect(jsonPath("$.data.content[0].status").value("REQUESTED"));
		authed(get("/api/v1/refunds").param("status", "PROCESSED"), finance)
				.andExpect(jsonPath("$.data.content.length()").value(0));
		authed(get("/api/v1/refunds"), buyer).andExpect(jsonPath("$.data.content.length()").value(1));
		authed(get("/api/v1/bookings/{id}/refunds", booking), buyer)
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].status").value("REQUESTED"));
		authed(get("/api/v1/refunds"), seller).andExpect(jsonPath("$.data.content.length()").value(0));
		authed(get("/api/v1/bookings/{id}/refunds", booking), seller).andExpect(status().isForbidden());
		String marketing = staffToken("mm@company.com", "MARKETING_MANAGER", jaipur, null);
		authed(get("/api/v1/refunds"), marketing).andExpect(status().isForbidden());

		// Rejected: the buyer hears why.
		Number refund = JsonPath.read(authed(get("/api/v1/refunds"), finance).andReturn().getResponse()
				.getContentAsString(), "$.data.content[0].id");
		postJsonAuthed(finance, "/api/v1/refunds/{id}/reject", Map.of("reason", "Paid by cheque, refunded offline"),
				refund.longValue()).andExpect(status().isOk());
		outbox.drain();
		assertThat(emails.sentTo("buyer@example.com", EmailMessage.Kind.NOTIFICATION))
				.anySatisfy(m -> assertThat(m.subject()).contains("not approved"));
		authed(get("/api/v1/bookings/{id}/refunds", booking), buyer)
				.andExpect(jsonPath("$.data[0].status").value("REJECTED"));
	}

	@Test
	void unroutedRefundsGoToHeadOffice() throws Exception {
		staff("finance.jaipur@company.com", "FINANCE_MANAGER", jaipur, null);
		String listing = publishedListing(admin, verifiedPlot(seller, null, admin, "Dudu"), PRICE);
		String booking = book(buyer, listing);
		String payment = JsonPath.read(postJsonAuthed(buyer, "/api/v1/bookings/{id}/payments", Map.of("amount", 100000),
				booking).andReturn().getResponse().getContentAsString(), "$.data.id");
		authed(post("/api/v1/payments/{id}/simulate-capture", payment), buyer).andExpect(status().isOk());
		postJsonAuthed(buyer, "/api/v1/bookings/{id}/cancel", Map.of("reason", "Changed my mind"), booking)
				.andExpect(status().isOk());
		outbox.drain();
		outbox.drain();
		assertThat(emails.sentTo("admin@company.com", EmailMessage.Kind.NOTIFICATION))
				.anySatisfy(m -> assertThat(m.subject()).startsWith("Refund to approve"));
		assertThat(emails.sentTo("finance.jaipur@company.com", EmailMessage.Kind.NOTIFICATION)).isEmpty();
	}

	@Test
	void marketingManagersRouteLeadsWithinTheirTeam() throws Exception {
		Team jaipurField = team(jaipur, "Jaipur Field");
		String marketing = staffToken("mm@company.com", "MARKETING_MANAGER", jaipur, jaipurSales);
		AppUser agent = staff("agent@company.com", "SALES_AGENT", jaipur, jaipurSales);
		String agentToken = accessToken(backOfficeLogin("agent@company.com", PASSWORD));
		AppUser cashier = staff("cashier@company.com", "FINANCE_EXECUTIVE", jaipur, jaipurSales);
		AppUser leaver = staff("leaver@company.com", "SALES_AGENT", jaipur, jaipurSales);
		leaver.setStatus(UserStatus.INACTIVE);
		userRepository.save(leaver);
		AppUser outsider = staff("outsider@company.com", "SALES_AGENT", jaipur, jaipurField);
		String listing = publishedListing(admin, verifiedPlot(seller, null, admin, "Sanganer"), PRICE);

		Number lead = JsonPath.read(postJsonAuthed(marketing, "/api/v1/inquiries", Map.of("listingId", listing,
				"customerUserId", userIdOf("buyer@example.com"), "message", "Saw the hoarding, call back"))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data.id");
		long id = lead.longValue();

		// Marketing assigns but does not work leads.
		updateLead(marketing, id, Map.of("status", "CONTACTED")).andExpect(status().isForbidden());
		updateLead(marketing, id, Map.of("assignedToUserId", cashier.getId())).andExpect(status().isBadRequest());
		updateLead(marketing, id, Map.of("assignedToUserId", leaver.getId())).andExpect(status().isBadRequest());
		updateLead(marketing, id, Map.of("assignedToUserId", userIdOf("buyer@example.com")))
				.andExpect(status().isBadRequest());
		updateLead(marketing, id, Map.of("assignedToUserId", outsider.getId())).andExpect(status().isForbidden());
		updateLead(marketing, id, Map.of("assignedToUserId", agent.getId())).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.assignedToUserId").value(agent.getId()));
		assertThat(jdbc.queryForMap("select team_id, branch_id from mg_spe_test.inquiries"))
				.containsEntry("team_id", jaipurSales.getId()).containsEntry("branch_id", jaipur.getId());
		outbox.drain();
		assertThat(emails.sentTo("agent@company.com", EmailMessage.Kind.NOTIFICATION))
				.anySatisfy(m -> assertThat(m.subject()).startsWith("Lead assigned to you"));

		// The agent works it, but cannot pass it on.
		authed(get("/api/v1/inquiries"), agentToken).andExpect(jsonPath("$.data.content.length()").value(1));
		updateLead(agentToken, id, Map.of("status", "CONTACTED")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("CONTACTED"));
		updateLead(agentToken, id, Map.of("assignedToUserId", outsider.getId())).andExpect(status().isForbidden());
	}

	@Test
	void buyersHearAboutTheirHoldsAndSeeTheirSavedListings() throws Exception {
		String listing = publishedListing(admin, verifiedPlot(seller, null, admin, "Bassi"), PRICE);

		// Saved or not: only for a signed-in customer.
		mvc.perform(get("/api/v1/listings/{id}", listing)).andExpect(jsonPath("$.data.favorite").doesNotExist());
		authed(get("/api/v1/listings/{id}", listing), admin).andExpect(jsonPath("$.data.favorite").doesNotExist());
		authed(get("/api/v1/listings/{id}", listing), buyer).andExpect(jsonPath("$.data.favorite").value(false));
		authed(put("/api/v1/me/favorites/{id}", listing), buyer).andExpect(status().isOk());
		authed(get("/api/v1/listings/{id}", listing), buyer).andExpect(jsonPath("$.data.favorite").value(true));
		authed(get("/api/v1/me/favorites"), buyer).andExpect(jsonPath("$.data[0].favorite").value(true));
		authed(delete("/api/v1/me/favorites/{id}", listing), buyer).andExpect(status().isOk());
		authed(get("/api/v1/listings/{id}", listing), buyer).andExpect(jsonPath("$.data.favorite").value(false));

		// Reserved online, then not paid in time.
		book(buyer, listing);
		outbox.drain();
		assertThat(emails.sentTo("buyer@example.com", EmailMessage.Kind.NOTIFICATION))
				.anySatisfy(m -> assertThat(m.subject()).startsWith("Unit reserved"));
		jdbc.update("update mg_spe_test.bookings set hold_expires_at = now() - interval '1 minute'");
		assertThat(bookingService.expireDue()).isEqualTo(1);
		outbox.drain();
		assertThat(emails.sentTo("buyer@example.com", EmailMessage.Kind.NOTIFICATION))
				.anySatisfy(m -> assertThat(m.subject()).contains("expired"));
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	/** An online plot routed to {@code branch}, verified by head office and published. */
	private String routedListing(Branch branch, String village) throws Exception {
		String plot = submittedPlot(seller, null, village);
		route(admin, plot, branch.getId(), null).andExpect(status().isOk());
		verify(plot, admin);
		return publishedListing(admin, plot, PRICE);
	}

	private String book(String token, String listing) throws Exception {
		return JsonPath.read(postJsonAuthed(token, "/api/v1/bookings", Map.of("listingId", listing,
				"unitId", unitId(listing, 0))).andExpect(status().isCreated()).andReturn().getResponse()
				.getContentAsString(), "$.data.id");
	}

	private ResultActions route(String token, String plot, Long branchId, Long teamId) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("branchId", branchId);
		body.put("teamId", teamId);
		return putJson(token, "/api/v1/plots/{id}/routing", body, plot);
	}

	private ResultActions updateLead(String token, long id, Map<String, Object> body) throws Exception {
		return authed(patch("/api/v1/inquiries/{id}", id).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body)), token);
	}

	private Branch branch(String code, String name) {
		Branch branch = new Branch();
		branch.setCode(code);
		branch.setName(name);
		return branchRepository.save(branch);
	}

	private Team team(Branch branch, String name) {
		Team team = new Team();
		team.setBranch(branch);
		team.setName(name);
		return teamRepository.save(team);
	}

	private AppUser staff(String email, String role, Branch branch, Team team) {
		AppUser user = createBackOfficeUser(email, role, false);
		user.setBranch(branch);
		user.setTeam(team);
		return userRepository.save(user);
	}

	private String staffToken(String email, String role, Branch branch, Team team) throws Exception {
		staff(email, role, branch, team);
		return accessToken(backOfficeLogin(email, PASSWORD));
	}
}
