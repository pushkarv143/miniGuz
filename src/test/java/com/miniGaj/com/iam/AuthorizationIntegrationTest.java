package com.miniGaj.com.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.Branch;
import com.miniGaj.com.iam.entity.Team;
import com.miniGaj.com.iam.enums.PermissionEffect;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.repository.BranchRepository;
import com.miniGaj.com.iam.repository.TeamRepository;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/**
 * The authorization engine end to end: JWT filter -> admin gate -> @RequirePermission
 * -> effective permissions (DENY > ALLOW > ROLE > default deny) -> record scope.
 * Uses the test-only AuthorizationProbeController in place of real business modules.
 */
class AuthorizationIntegrationTest extends IamIntegrationTest {

	@Autowired private BranchRepository branchRepository;
	@Autowired private TeamRepository teamRepository;

	private Branch delhi;
	private Branch mumbai;
	private Team delhiNorth;
	private Team delhiSouth;

	@BeforeEach
	void organisation() {
		delhi = branch("DEL", "Delhi");
		mumbai = branch("MUM", "Mumbai");
		delhiNorth = team(delhi, "Delhi North");
		delhiSouth = team(delhi, "Delhi South");
	}

	// ------------------------------------------------------------------
	// Permission checks
	// ------------------------------------------------------------------

	/** The worked example from the spec: role grants + user ALLOW + user DENY. */
	@Test
	void amitSalesAgentWithUserOverrides() throws Exception {
		AppUser amit = employee("amit@company.com", "SALES_AGENT", delhiNorth);
		addOverride(amit, "REPORT_VIEW", PermissionEffect.ALLOW);
		addOverride(amit, "LEAD_DELETE", PermissionEffect.DENY);
		String token = tokenOf("amit@company.com");

		authed(get("/api/v1/test/reports"), token).andExpect(status().isOk());
		authed(delete("/api/v1/test/leads/100"), token)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
		assertThat(countRows("audit_logs where action = 'PERMISSION_DENIED' and entity_id = 'LEAD_DELETE'"))
				.isEqualTo(1);
	}

	@Test
	void userDenyBeatsARoleThatGrantsThePermission() throws Exception {
		AppUser admin = employee("admin@company.com", "ADMIN", null);
		addOverride(admin, "LEAD_DELETE", PermissionEffect.DENY);
		authed(delete("/api/v1/test/leads/1"), tokenOf("admin@company.com")).andExpect(status().isForbidden());
	}

	@Test
	void customersCannotReachAdminApisOrBackOfficeFeatures() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		String token = accessToken(customerLogin("john@example.com", PASSWORD));

		authed(get("/api/v1/admin/test/ping"), token)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
		authed(get("/api/v1/test/reports"), token).andExpect(status().isForbidden());
	}

	@Test
	void anonymousCallersGet401NotForbidden() throws Exception {
		mvc.perform(get("/api/v1/admin/test/ping"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
		mvc.perform(get("/api/v1/test/reports")).andExpect(status().isUnauthorized());
	}

	@Test
	void backOfficeUserWithoutThePermissionIsForbidden() throws Exception {
		employee("agent@company.com", "SALES_AGENT", delhiNorth);
		employee("admin@company.com", "ADMIN", null);
		authed(get("/api/v1/admin/test/ping"), tokenOf("agent@company.com")).andExpect(status().isForbidden());
		authed(get("/api/v1/admin/test/ping"), tokenOf("admin@company.com")).andExpect(status().isOk());
	}

	@Test
	void anyOfSeveralPermissionsIsEnough() throws Exception {
		AppUser exporter = employee("exporter@company.com", "SALES_AGENT", delhiNorth);
		addOverride(exporter, "REPORT_EXPORT", PermissionEffect.ALLOW);
		employee("agent@company.com", "SALES_AGENT", delhiNorth);

		authed(get("/api/v1/test/any-report"), tokenOf("exporter@company.com")).andExpect(status().isOk());
		authed(get("/api/v1/test/any-report"), tokenOf("agent@company.com")).andExpect(status().isForbidden());
	}

	@Test
	void serviceMethodsAreProtectedEvenBehindALooserEndpoint() throws Exception {
		employee("agent@company.com", "SALES_AGENT", delhiNorth);
		employee("finance@company.com", "FINANCE_MANAGER", delhiNorth);

		authed(post("/api/v1/test/refund"), tokenOf("agent@company.com")).andExpect(status().isForbidden());
		authed(post("/api/v1/test/refund"), tokenOf("finance@company.com"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.result").value("refunded"));
	}

	// ------------------------------------------------------------------
	// Record scope: OWN / TEAM / BRANCH / ALL
	// ------------------------------------------------------------------

	@Test
	void ownScopeAgentSeesOnlyTheirOwnLeads() throws Exception {
		AppUser agent = employee("agent@company.com", "SALES_AGENT", delhiNorth);
		AppUser colleague = employee("colleague@company.com", "SALES_AGENT", delhiNorth);
		String token = tokenOf("agent@company.com");

		lead(token, agent.getId(), delhiNorth).andExpect(status().isOk());
		lead(token, colleague.getId(), delhiNorth)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));

		authed(get("/api/v1/test/leads/scope"), token)
				.andExpect(jsonPath("$.data.scope").value("OWN"))
				.andExpect(jsonPath("$.data.userId").value(agent.getId()));
	}

	@Test
	void teamScopeManagerSeesTheTeamButNotOtherTeams() throws Exception {
		employee("manager@company.com", "SALES_MANAGER", delhiNorth);
		AppUser northAgent = employee("north@company.com", "SALES_AGENT", delhiNorth);
		AppUser southAgent = employee("south@company.com", "SALES_AGENT", delhiSouth);
		String token = tokenOf("manager@company.com");

		lead(token, northAgent.getId(), delhiNorth).andExpect(status().isOk());
		lead(token, southAgent.getId(), delhiSouth).andExpect(status().isForbidden());
	}

	@Test
	void branchScopeCoversEveryTeamInTheBranchOnly() throws Exception {
		employee("pm@company.com", "PROPERTY_MANAGER", delhiNorth);
		String token = tokenOf("pm@company.com");

		property(token, delhiSouth, delhi).andExpect(status().isOk());
		property(token, null, mumbai).andExpect(status().isForbidden());
	}

	@Test
	void allScopeSeesEverything() throws Exception {
		employee("admin@company.com", "ADMIN", null);
		AppUser southAgent = employee("south@company.com", "SALES_AGENT", delhiSouth);
		lead(tokenOf("admin@company.com"), southAgent.getId(), delhiSouth).andExpect(status().isOk());
		property(tokenOf("admin@company.com"), null, mumbai).andExpect(status().isOk());
	}

	@Test
	void userAllowWithAScopeNarrowsTheRoleScope() throws Exception {
		AppUser manager = employee("manager@company.com", "SALES_MANAGER", delhiNorth);
		AppUser northAgent = employee("north@company.com", "SALES_AGENT", delhiNorth);
		addOverride(manager, "LEAD_VIEW", PermissionEffect.ALLOW, PermissionScope.OWN);

		lead(tokenOf("manager@company.com"), northAgent.getId(), delhiNorth).andExpect(status().isForbidden());
	}

	// ------------------------------------------------------------------
	// Caching
	// ------------------------------------------------------------------

	@Test
	void permissionChangesApplyOnceTheCacheIsEvicted() throws Exception {
		AppUser agent = employee("agent@company.com", "SALES_AGENT", delhiNorth);
		String token = tokenOf("agent@company.com");
		authed(get("/api/v1/test/reports"), token).andExpect(status().isForbidden());

		addOverride(agent, "REPORT_VIEW", PermissionEffect.ALLOW);
		// Written behind the service's back: still cached as denied...
		authed(get("/api/v1/test/reports"), token).andExpect(status().isForbidden());
		// ...until the change is signalled, as the admin services do.
		accessProfileService.evictUser(agent.getId());
		authed(get("/api/v1/test/reports"), token).andExpect(status().isOk());
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private ResultActions lead(String token, Long owner, Team team) throws Exception {
		return authed(get("/api/v1/test/lead").param("owner", String.valueOf(owner))
				.param("team", String.valueOf(team.getId()))
				.param("branch", String.valueOf(team.getBranch().getId())), token);
	}

	private ResultActions property(String token, Team team, Branch branch) throws Exception {
		var request = get("/api/v1/test/property").param("owner", "999999").param("branch", String.valueOf(branch.getId()));
		if (team != null) {
			request.param("team", String.valueOf(team.getId()));
		}
		return authed(request, token);
	}

	private String tokenOf(String email) throws Exception {
		return accessToken(backOfficeLogin(email, PASSWORD));
	}

	private AppUser employee(String email, String role, Team team) {
		AppUser user = createBackOfficeUser(email, role, false);
		if (team != null) {
			user.setTeam(team);
			user.setBranch(team.getBranch());
			user = userRepository.save(user);
		}
		return user;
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
