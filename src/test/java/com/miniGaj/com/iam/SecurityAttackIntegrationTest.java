package com.miniGaj.com.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.Branch;
import com.miniGaj.com.iam.entity.Team;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.repository.BranchRepository;
import com.miniGaj.com.iam.repository.TeamRepository;
import com.miniGaj.com.iam.security.JwtService;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/**
 * Attacks the spec calls out that are not covered elsewhere: token tampering,
 * IDOR through a scoped admin, a refresh race, mass assignment, and a locked
 * account holding a still-valid session.
 */
class SecurityAttackIntegrationTest extends IamIntegrationTest {

	@Autowired private JwtService jwtService;
	@Autowired private BranchRepository branchRepository;
	@Autowired private TeamRepository teamRepository;

	// ------------------------------------------------------------------
	// Token tampering
	// ------------------------------------------------------------------

	@Test
	void aValidlySignedTokenPointingAtSomeoneElsesSessionIsRejected() throws Exception {
		registerVerified("alice@example.com", PASSWORD);
		registerVerified("bob@example.com", PASSWORD);
		String bobLogin = customerLogin("bob@example.com", PASSWORD);
		AppUser alice = userRepository.findByEmailIgnoreCase("alice@example.com").orElseThrow();

		// Even with the signing key, pairing Alice with Bob's live session does not work.
		String crossed = jwtService.issueAccessToken(alice, UUID.fromString(sessionId(bobLogin)));
		authed(get("/api/v1/auth/me"), crossed)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		// And a session that never existed:
		authed(get("/api/v1/auth/me"), jwtService.issueAccessToken(alice, UUID.randomUUID()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("SESSION_REVOKED"));
	}

	@Test
	void editingTheTokenPayloadToBecomeAnAdminFails() throws Exception {
		registerVerified("alice@example.com", PASSWORD);
		String token = accessToken(customerLogin("alice@example.com", PASSWORD));
		String[] parts = token.split("\\.");
		String payload = new String(java.util.Base64.getUrlDecoder().decode(parts[1]));
		String elevated = java.util.Base64.getUrlEncoder().withoutPadding()
				.encodeToString(payload.replace("\"CUSTOMER\"", "\"BACK_OFFICE\"").getBytes());

		authed(get("/api/v1/admin/users"), parts[0] + "." + elevated + "." + parts[2])
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
	}

	@Test
	void aLockedAccountsLiveSessionStopsWorkingImmediately() throws Exception {
		registerVerified("alice@example.com", PASSWORD);
		String token = accessToken(customerLogin("alice@example.com", PASSWORD));
		AppUser alice = userRepository.findByEmailIgnoreCase("alice@example.com").orElseThrow();
		alice.setStatus(UserStatus.LOCKED); // e.g. changed directly in the database, sessions untouched
		userRepository.save(alice);

		authed(get("/api/v1/auth/me"), token)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("ACCOUNT_LOCKED"));
	}

	// ------------------------------------------------------------------
	// Refresh race
	// ------------------------------------------------------------------

	@Test
	void twoConcurrentRefreshesWithTheSameTokenCannotBothSucceed() throws Exception {
		registerVerified("alice@example.com", PASSWORD);
		String refreshToken = refreshToken(customerLogin("alice@example.com", PASSWORD));

		ExecutorService pool = Executors.newFixedThreadPool(2);
		CountDownLatch go = new CountDownLatch(1);
		Callable<Integer> attempt = () -> {
			go.await();
			return refresh(refreshToken).andReturn().getResponse().getStatus();
		};
		List<Future<Integer>> results = new ArrayList<>(List.of(pool.submit(attempt), pool.submit(attempt)));
		go.countDown();
		List<Integer> statuses = new ArrayList<>();
		for (Future<Integer> result : results) {
			statuses.add(result.get());
		}
		pool.shutdown();

		// The row lock serialises them: one rotates, the other presents a rotated token
		// (reuse) and kills the session - so no attacker can keep a parallel copy alive.
		assertThat(statuses).containsExactlyInAnyOrder(200, 401);
		assertThat(countRows("user_sessions where revoked_at is not null")).isEqualTo(1);
	}

	// ------------------------------------------------------------------
	// IDOR through a scoped admin
	// ------------------------------------------------------------------

	@Test
	void aBranchScopedAdminCannotSeeOrChangeUsersOfAnotherBranch() throws Exception {
		Team delhi = team("DEL", "Delhi");
		Team mumbai = team("MUM", "Mumbai");
		AppUser superAdmin = createBackOfficeUser("super@company.com", "SUPER_ADMIN", false);
		String superToken = accessToken(backOfficeLogin("super@company.com", PASSWORD));

		// A role that may view / edit users, but only within the admin's own branch.
		long roleId = id(send(post("/api/v1/admin/roles"), superToken, Map.of("name", "BRANCH_USER_ADMIN",
				"permissions", List.of(
						Map.of("permissionId", permissionId("USER_VIEW"), "scope", "BRANCH"),
						Map.of("permissionId", permissionId("USER_UPDATE"), "scope", "BRANCH")))));
		AppUser branchAdmin = employee("delhi-admin@company.com", delhi);
		send(put("/api/v1/admin/users/" + branchAdmin.getId() + "/roles"), superToken, Map.of("roleIds", List.of(roleId)))
				.andExpect(status().isOk());
		AppUser delhiAgent = employee("delhi-agent@company.com", delhi);
		AppUser mumbaiAgent = employee("mumbai-agent@company.com", mumbai);
		String token = accessToken(backOfficeLogin("delhi-admin@company.com", PASSWORD));

		authed(get("/api/v1/admin/users/" + delhiAgent.getId()), token).andExpect(status().isOk());
		authed(get("/api/v1/admin/users/" + mumbaiAgent.getId()), token).andExpect(status().isForbidden());
		authed(get("/api/v1/admin/users/" + superAdmin.getId()), token).andExpect(status().isForbidden());
		authed(get("/api/v1/admin/users").param("size", "50"), token)
				.andExpect(jsonPath("$.data.content[*].email").value(Matchers.containsInAnyOrder(
						"delhi-admin@company.com", "delhi-agent@company.com")));

		send(put("/api/v1/admin/users/" + mumbaiAgent.getId()), token, Map.of("firstName", "Hacked"))
				.andExpect(status().isForbidden());
		// Nor can a Delhi user be pushed into Mumbai, out of the admin's reach.
		send(put("/api/v1/admin/users/" + delhiAgent.getId()), token,
				Map.of("firstName", "Moved", "teamId", mumbai.getId()))
				.andExpect(status().isForbidden());
		assertThat(userRepository.findById(mumbaiAgent.getId()).orElseThrow().getFirstName()).isEqualTo("Test");
	}

	// ------------------------------------------------------------------
	// Mass assignment
	// ------------------------------------------------------------------

	@Test
	void adminProfileUpdatesIgnoreFieldsTheyDoNotDeclare() throws Exception {
		createBackOfficeUser("admin@company.com", "ADMIN", false);
		AppUser agent = createBackOfficeUser("agent@company.com", "SALES_AGENT", false);
		String token = accessToken(backOfficeLogin("admin@company.com", PASSWORD));

		send(put("/api/v1/admin/users/" + agent.getId()), token, Map.of(
				"firstName", "Renamed", "email", "attacker@evil.com", "userType", "CUSTOMER",
				"status", "ACTIVE", "emailVerified", false, "tokenVersion", 0, "roles", List.of("SUPER_ADMIN")))
				.andExpect(status().isOk());

		AppUser after = userRepository.findById(agent.getId()).orElseThrow();
		assertThat(after.getFirstName()).isEqualTo("Renamed");
		assertThat(after.getEmail()).isEqualTo("agent@company.com");
		assertThat(after.getUserType()).isEqualTo(UserType.BACK_OFFICE);
		assertThat(userRoleRepository.findByUserIdWithRole(agent.getId()))
				.extracting(ur -> ur.getRole().getName()).containsExactly("SALES_AGENT");
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private ResultActions send(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
		return authed(request.contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(body)), token);
	}

	private static long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id")).longValue();
	}

	private long permissionId(String code) {
		return permissionRepository.findByCode(code).orElseThrow().getId();
	}

	private AppUser employee(String email, Team team) {
		AppUser user = createBackOfficeUser(email, "SALES_AGENT", false);
		user.setTeam(team);
		user.setBranch(team.getBranch());
		return userRepository.save(user);
	}

	private Team team(String code, String name) {
		Branch branch = new Branch();
		branch.setCode(code);
		branch.setName(name);
		branch = branchRepository.save(branch);
		Team team = new Team();
		team.setBranch(branch);
		team.setName(name + " Team");
		return teamRepository.save(team);
	}
}
