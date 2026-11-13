package com.miniGaj.com.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.Branch;
import com.miniGaj.com.iam.entity.Team;
import com.miniGaj.com.iam.mail.EmailMessage;
import com.miniGaj.com.iam.repository.BranchRepository;
import com.miniGaj.com.iam.repository.TeamRepository;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/**
 * Phase 12: the original agent-registration / sub-agent / approval-queue / referral
 * flows, on IAM users and scopes.
 */
class AgentNetworkIntegrationTest extends IamIntegrationTest {

	@Autowired private BranchRepository branchRepository;
	@Autowired private TeamRepository teamRepository;

	private Team jaipurNorth;
	private Team delhiSouth;
	private String admin;

	@BeforeEach
	void organisation() throws Exception {
		Branch jaipur = branch("JAI", "Jaipur");
		Branch delhi = branch("DEL", "Delhi");
		jaipurNorth = team(jaipur, "Jaipur North");
		delhiSouth = team(delhi, "Delhi South");
		createBackOfficeUser("admin@company.com", "ADMIN", false);
		admin = accessToken(backOfficeLogin("admin@company.com", PASSWORD));
	}

	// ------------------------------------------------------------------
	// Onboarding and approval
	// ------------------------------------------------------------------

	@Test
	void adminOnboardsAnAgentWhoSetsTheirOwnPassword() throws Exception {
		String body = createAgent(admin, agent("ravi@agents.com", null, jaipurNorth.getId()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("ACTIVE"))
				.andExpect(jsonPath("$.data.agentCode").value(org.hamcrest.Matchers.matchesPattern("AG\\d{6}")))
				.andExpect(jsonPath("$.data.depth").value(0))
				.andReturn().getResponse().getContentAsString();

		// No password anywhere: the agent gets an invitation link.
		assertThat(body).doesNotContainIgnoringCase("password");
		String ravi = activate("ravi@agents.com");
		authed(get("/api/v1/agents/me"), ravi)
				.andExpect(jsonPath("$.data.email").value("ravi@agents.com"))
				.andExpect(jsonPath("$.data.teamId").value(jaipurNorth.getId().intValue()));
		authed(get("/api/v1/auth/me"), ravi).andExpect(jsonPath("$.data.roles[0]").value("SALES_AGENT"));
	}

	@Test
	void onboardingKeepsTheAgentsPersonalDetailsAndAddress() throws Exception {
		Map<String, Object> body = agent("meena@agents.com", null, jaipurNorth.getId());
		body.put("dateOfBirth", "1990-04-12");
		body.put("gender", "FEMALE");
		body.put("maritalStatus", "MARRIED");
		body.put("occupation", "Land consultant");
		body.put("whatsappNo", "98290 11111");
		body.put("alternateNo", "9829022222");
		body.put("preferredLanguage", "hi");
		body.put("agentType", "PLOT_LISTING");
		body.put("address", Map.of("type", "HOME", "line1", "12 Station Road", "village", "Bassi",
				"tehsil", "Bassi", "district", "Jaipur", "state", "Rajasthan", "postalCode", "303301"));
		Long meena = Long.valueOf(JsonPath.read(createAgent(admin, body).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString(), "$.data.userId").toString());

		authed(get("/api/v1/agents/" + meena), admin)
				.andExpect(jsonPath("$.data.dateOfBirth").value("1990-04-12"))
				.andExpect(jsonPath("$.data.gender").value("FEMALE"))
				.andExpect(jsonPath("$.data.maritalStatus").value("MARRIED"))
				.andExpect(jsonPath("$.data.occupation").value("Land consultant"))
				.andExpect(jsonPath("$.data.whatsappNo").value("+919829011111"))
				.andExpect(jsonPath("$.data.alternateNo").value("+919829022222"))
				.andExpect(jsonPath("$.data.preferredLanguage").value("hi"))
				.andExpect(jsonPath("$.data.agentType").value("PLOT_LISTING"))
				.andExpect(jsonPath("$.data.address.line1").value("12 Station Road"))
				.andExpect(jsonPath("$.data.address.state").value("Rajasthan"))
				.andExpect(jsonPath("$.data.address.primary").value(true));

		// An address without the required fields is refused before anything is saved.
		Map<String, Object> bad = agent("bad@agents.com", null, jaipurNorth.getId());
		bad.put("address", Map.of("type", "HOME", "line1", "Somewhere"));
		createAgent(admin, bad).andExpect(status().isBadRequest());
	}

	@Test
	void subAgentsWaitForApprovalByTheirManager() throws Exception {
		createAgent(admin, agent("ravi@agents.com", null, jaipurNorth.getId()));
		String ravi = activate("ravi@agents.com");
		Long raviId = userId("ravi@agents.com");

		String sub = createAgent(ravi, agent("sita@agents.com", null, null))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("PENDING_APPROVAL"))
				.andExpect(jsonPath("$.data.sponsor.userId").value(raviId.intValue()))
				.andExpect(jsonPath("$.data.teamId").value(jaipurNorth.getId().intValue()))
				.andExpect(jsonPath("$.data.depth").value(1))
				.andReturn().getResponse().getContentAsString();
		Long sitaId = ((Number) JsonPath.read(sub, "$.data.userId")).longValue();
		assertThat(emails.sentTo("sita@agents.com", EmailMessage.Kind.INVITATION)).isEmpty();
		// "Resend invitation" on her user page must not let her in before approval.
		authed(post("/api/v1/admin/users/{id}/resend-invitation", sitaId), admin)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("waiting for approval")));
		assertThat(emails.sentTo("sita@agents.com", EmailMessage.Kind.INVITATION)).isEmpty();

		// The agent cannot approve their own recruit; the team's sales manager can.
		authed(post("/api/v1/agents/{id}/approve", sitaId), ravi).andExpect(status().isForbidden());
		AppUser manager = createBackOfficeUser("manager@company.com", "SALES_MANAGER", false);
		manager.setTeam(jaipurNorth);
		manager.setBranch(jaipurNorth.getBranch());
		userRepository.save(manager);
		String managerToken = accessToken(backOfficeLogin("manager@company.com", PASSWORD));

		authed(get("/api/v1/agents").param("status", "PENDING_APPROVAL"), managerToken)
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].userId").value(sitaId.intValue()));
		authed(post("/api/v1/agents/{id}/approve", sitaId), managerToken)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("ACTIVE"));
		assertThat(emails.sentTo("sita@agents.com", EmailMessage.Kind.INVITATION)).hasSize(1);
		authed(post("/api/v1/agents/{id}/approve", sitaId), managerToken).andExpect(status().isConflict());
	}

	@Test
	void agentsSeeTheirDownlineOnly() throws Exception {
		createAgent(admin, agent("ravi@agents.com", null, jaipurNorth.getId()));
		createAgent(admin, agent("amit@agents.com", null, delhiSouth.getId()));
		String ravi = activate("ravi@agents.com");
		String amit = activate("amit@agents.com");
		Long sita = createActiveAgent(agent("sita@agents.com", userId("ravi@agents.com"), null));
		Long gita = createActiveAgent(agent("gita@agents.com", sita, null));

		authed(get("/api/v1/agents"), ravi)
				.andExpect(jsonPath("$.data.content.length()").value(3)); // self + sita + gita
		authed(get("/api/v1/agents/{id}", gita), ravi).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.depth").value(2));
		authed(get("/api/v1/agents/{id}", userId("ravi@agents.com")), ravi)
				.andExpect(jsonPath("$.data.downlineCount").value(2));
		// Another branch's agent sees none of it.
		authed(get("/api/v1/agents/{id}", sita), amit).andExpect(status().isForbidden());
		authed(get("/api/v1/agents").param("sponsorUserId", String.valueOf(sita)), amit)
				.andExpect(jsonPath("$.data.content.length()").value(0));
		// Direct sub-agents of one agent (the old agent-list/{agentId}).
		authed(get("/api/v1/agents").param("sponsorUserId", String.valueOf(sita)), ravi)
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].userId").value(gita.intValue()));
	}

	@Test
	void rejectedAgentsNeverGetAccess() throws Exception {
		createAgent(admin, agent("ravi@agents.com", null, jaipurNorth.getId()));
		String ravi = activate("ravi@agents.com");
		String sub = createAgent(ravi, agent("sita@agents.com", null, null)).andReturn().getResponse().getContentAsString();
		Long sitaId = ((Number) JsonPath.read(sub, "$.data.userId")).longValue();

		authed(post("/api/v1/agents/{id}/reject", sitaId).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("reason", "Incomplete documents"))), admin)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("REJECTED"))
				.andExpect(jsonPath("$.data.rejectionReason").value("Incomplete documents"));
		assertThat(userRepository.findById(sitaId).orElseThrow().getDeletedAt()).isNotNull();
		authed(post("/api/v1/agents/{id}/approve", sitaId), admin).andExpect(status().isConflict());
	}

	@Test
	void suspendingAnAgentSignsThemOut() throws Exception {
		createAgent(admin, agent("ravi@agents.com", null, jaipurNorth.getId()));
		String ravi = activate("ravi@agents.com");
		Long raviId = userId("ravi@agents.com");

		authed(patch("/api/v1/agents/{id}", raviId).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("status", "SUSPENDED", "commissionRate", 2.5))), admin)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("SUSPENDED"))
				.andExpect(jsonPath("$.data.commissionRate").value(2.5));
		authed(get("/api/v1/agents/me"), ravi).andExpect(status().isUnauthorized());
		login("/api/v1/auth/backoffice/login", "ravi@agents.com", PASSWORD).andExpect(status().isForbidden());

		authed(patch("/api/v1/agents/{id}", raviId).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("status", "ACTIVE"))), admin).andExpect(status().isOk());
		backOfficeLogin("ravi@agents.com", PASSWORD);
	}

	// ------------------------------------------------------------------
	// Customers and referrals
	// ------------------------------------------------------------------

	@Test
	void agentOnboardsACustomerWhoClaimsTheAccountWithAnOtp() throws Exception {
		createAgent(admin, agent("ravi@agents.com", null, jaipurNorth.getId()));
		String ravi = activate("ravi@agents.com");
		createAgent(admin, agent("amit@agents.com", null, delhiSouth.getId()));
		String amit = activate("amit@agents.com");

		String onboarded = authed(post("/api/v1/customers").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("firstName", "Kamla", "phone", "9876543210"))), ravi)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.phone").value("+919876543210"))
				.andReturn().getResponse().getContentAsString();
		Long kamla = ((Number) JsonPath.read(onboarded, "$.data.userId")).longValue();
		// The same number cannot be onboarded twice.
		authed(post("/api/v1/customers").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("firstName", "K", "phone", "+91 98765 43210"))), amit)
				.andExpect(status().isConflict());

		// Her first OTP sign-in proves the phone and opens the account the agent made.
		String token = otpLogin("9876543210", "+919876543210");
		authed(get("/api/v1/auth/me"), token)
				.andExpect(jsonPath("$.data.id").value(kamla.intValue()))
				.andExpect(jsonPath("$.data.phoneVerified").value(true));
		authed(get("/api/v1/me/consents"), token)
				.andExpect(jsonPath("$.data[?(@.type == 'TERMS')].upToDate").value(false));

		// CUSTOMER_VIEW (OWN) reaches the customers an agent onboarded - and only those.
		authed(get("/api/v1/admin/customers/{id}", kamla), ravi)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profile.signupChannel").value("ADMIN_PANEL"));
		authed(get("/api/v1/admin/customers/{id}", kamla), amit).andExpect(status().isForbidden());
	}

	@Test
	void signupWithAnAgentCodeAttributesTheCustomer() throws Exception {
		String created = createAgent(admin, agent("ravi@agents.com", null, jaipurNorth.getId()))
				.andReturn().getResponse().getContentAsString();
		String agentCode = JsonPath.read(created, "$.data.agentCode");
		String ravi = activate("ravi@agents.com");

		Map<String, Object> body = registration("john@example.com", PASSWORD);
		body.put("referralCode", agentCode.toLowerCase());
		postJson("/api/v1/auth/customer/register", body).andExpect(status().isCreated());

		authed(get("/api/v1/admin/customers/{id}", userId("john@example.com")), ravi).andExpect(status().isOk());
	}

	@Test
	void customersInviteFriendsWithTheirReferralCode() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		String john = accessToken(customerLogin("john@example.com", PASSWORD));
		String code = JsonPath.read(authed(get("/api/v1/me/referral"), john).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(), "$.data.code");
		// Stable: the same code every time.
		authed(get("/api/v1/me/referral"), john).andExpect(jsonPath("$.data.code").value(code));

		Map<String, Object> mary = registration("mary@example.com", PASSWORD);
		mary.put("referralCode", code);
		postJson("/api/v1/auth/customer/register", mary).andExpect(status().isCreated());

		authed(get("/api/v1/me/referral"), john)
				.andExpect(jsonPath("$.data.usedCount").value(1))
				.andExpect(jsonPath("$.data.referrals[0].firstName").value("John"))
				.andExpect(jsonPath("$.data.referrals[0].status").value("PENDING"));
		assertThat(countRows("referrals")).isEqualTo(1);
	}

	@Test
	void anUnknownCodeFailsTheSignupCleanly() throws Exception {
		Map<String, Object> body = registration("john@example.com", PASSWORD);
		body.put("referralCode", "NOPE1234");
		postJson("/api/v1/auth/customer/register", body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.details[0].field").value("referralCode"));
		assertThat(countRows("users where email = 'john@example.com'")).isZero();
	}

	@Test
	void customersCannotUseAgentApis() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		String john = accessToken(customerLogin("john@example.com", PASSWORD));
		createAgent(john, agent("x@agents.com", null, null)).andExpect(status().isForbidden());
		authed(get("/api/v1/agents"), john).andExpect(status().isForbidden());
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private static Map<String, Object> agent(String email, Long sponsorUserId, Long teamId) {
		Map<String, Object> body = new HashMap<>();
		body.put("firstName", email.substring(0, email.indexOf('@')));
		body.put("email", email);
		body.put("phone", "9123456789");
		if (sponsorUserId != null) {
			body.put("sponsorUserId", sponsorUserId);
		}
		if (teamId != null) {
			body.put("teamId", teamId);
		}
		return body;
	}

	private ResultActions createAgent(String token, Map<String, Object> body) throws Exception {
		return authed(post("/api/v1/agents").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body)), token);
	}

	/** Admin onboards (auto-approved) and the agent accepts the invitation. */
	private Long createActiveAgent(Map<String, Object> body) throws Exception {
		String created = createAgent(admin, body).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("ACTIVE"))
				.andReturn().getResponse().getContentAsString();
		activate((String) body.get("email"));
		return ((Number) JsonPath.read(created, "$.data.userId")).longValue();
	}

	private String activate(String email) throws Exception {
		postJson("/api/v1/auth/invitation/accept", Map.of(
				"token", emails.lastToken(email, EmailMessage.Kind.INVITATION), "password", PASSWORD))
				.andExpect(status().isOk());
		return accessToken(backOfficeLogin(email, PASSWORD));
	}

	private Long userId(String email) {
		return userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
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
}
