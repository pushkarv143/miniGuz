package com.miniGaj.com.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.PermissionEffect;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.mail.EmailMessage.Kind;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/** Admin user / role / permission / audit APIs, with the privilege-escalation rules. */
class AdminApiIntegrationTest extends IamIntegrationTest {

	private AppUser superAdmin;
	private AppUser admin;
	private AppUser agent;
	private String superToken;
	private String adminToken;

	@BeforeEach
	void people() throws Exception {
		superAdmin = createBackOfficeUser("super@company.com", "SUPER_ADMIN", false);
		admin = createBackOfficeUser("admin@company.com", "ADMIN", false);
		agent = createBackOfficeUser("agent@company.com", "SALES_AGENT", false);
		superToken = tokenOf("super@company.com");
		adminToken = tokenOf("admin@company.com");
	}

	// ------------------------------------------------------------------
	// Onboarding
	// ------------------------------------------------------------------

	@Test
	void adminCreatesAndInvitesAnEmployeeWhoThenActivatesTheAccount() throws Exception {
		long branchId = id(send(post("/api/v1/admin/branches"), adminToken, Map.of("code", "DEL", "name", "Delhi"))
				.andExpect(status().isCreated()));
		long teamId = id(send(post("/api/v1/admin/branches/" + branchId + "/teams"), adminToken,
				Map.of("name", "Delhi North")).andExpect(status().isCreated()));

		send(post("/api/v1/admin/users"), adminToken, Map.of(
				"firstName", "Rahul", "lastName", "Sharma", "email", "Rahul@Company.com",
				"roleIds", List.of(roleId("SALES_AGENT")), "permissionIds", List.of(permissionId("REPORT_VIEW")),
				"teamId", teamId))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.user.email").value("rahul@company.com"))
				.andExpect(jsonPath("$.data.user.status").value("PENDING_INVITATION"))
				.andExpect(jsonPath("$.data.user.userType").value("BACK_OFFICE"))
				.andExpect(jsonPath("$.data.user.branchId").value(branchId))
				.andExpect(jsonPath("$.data.user.teamId").value(teamId))
				.andExpect(jsonPath("$.data.roles[0].name").value("SALES_AGENT"))
				.andExpect(jsonPath("$.data.effectivePermissions").value(Matchers.hasItem("REPORT_VIEW")));

		postJson("/api/v1/auth/invitation/accept", Map.of(
				"token", emails.lastToken("rahul@company.com", Kind.INVITATION), "password", PASSWORD))
				.andExpect(status().isOk());
		authed(get("/api/v1/auth/me"), tokenOf("rahul@company.com"))
				.andExpect(jsonPath("$.data.roles").value(Matchers.contains("SALES_AGENT")))
				.andExpect(jsonPath("$.data.scopes.LEAD_VIEW").value("OWN"));
		assertThat(countRows("audit_logs where action in ('USER_CREATED', 'USER_INVITED')")).isEqualTo(2);
	}

	@Test
	void creatingUsersNeedsThePermissionAndValidInput() throws Exception {
		Map<String, Object> body = Map.of("firstName", "Rahul", "email", "admin@company.com");
		send(post("/api/v1/admin/users"), adminToken, body)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("DUPLICATE_EMAIL"));
		send(post("/api/v1/admin/users"), adminToken, Map.of("firstName", "X", "email", "x@company.com",
				"roleIds", List.of(999999)))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("ROLE_NOT_FOUND"));
		send(post("/api/v1/admin/users"), tokenOf("agent@company.com"), Map.of("firstName", "X", "email", "y@company.com"))
				.andExpect(status().isForbidden());

		registerVerified("john@example.com", PASSWORD);
		send(post("/api/v1/admin/users"), accessToken(customerLogin("john@example.com", PASSWORD)),
				Map.of("firstName", "X", "email", "z@company.com"))
				.andExpect(status().isForbidden());

		// Someone who can assign roles must give one: a role-less employee can sign in but do nothing.
		send(post("/api/v1/admin/users"), adminToken, Map.of("firstName", "X", "email", "norole@company.com"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
		assertThat(countRows("users where email = 'norole@company.com'")).isZero();
	}

	@Test
	void employeePhonesUseTheSameFormatAsEveryOtherForm() throws Exception {
		String created = send(post("/api/v1/admin/users"), adminToken, Map.of("firstName", "Rahul",
				"email", "rahul@company.com", "phone", "98765 43210", "roleIds", List.of(roleId("SALES_AGENT"))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.user.phone").value("+919876543210"))
				.andReturn().getResponse().getContentAsString();
		Long rahul = ((Number) JsonPath.read(created, "$.data.user.id")).longValue();

		send(put("/api/v1/admin/users/" + rahul), adminToken, Map.of("firstName", "Rahul", "phone", "+91 98290 11111"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.user.phone").value("+919829011111"));
	}

	@Test
	void aVerifiedSignInNumberIsChangedOnlyByItsOwner() throws Exception {
		phoneSignup("9876543210", "+919876543210", "Kamla");
		Long kamla = userRepository.findAll().stream().filter(u -> "+919876543210".equals(u.getPhone()))
				.findFirst().orElseThrow().getId();

		send(put("/api/v1/admin/users/" + kamla), adminToken, Map.of("firstName", "Kamla", "phone", "9999999999"))
				.andExpect(status().isConflict());
		// Clearing it would leave a phone-only customer with no way to sign in.
		send(put("/api/v1/admin/users/" + kamla), adminToken, Map.of("firstName", "Kamla"))
				.andExpect(status().isConflict());
		send(put("/api/v1/admin/users/" + kamla), adminToken,
				Map.of("firstName", "Kamla Devi", "phone", "+91 98765 43210"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.user.firstName").value("Kamla Devi"));
	}

	// ------------------------------------------------------------------
	// Privilege escalation
	// ------------------------------------------------------------------

	@Test
	void adminCannotHandOutOrTouchSuperAdminPower() throws Exception {
		send(put("/api/v1/admin/users/" + agent.getId() + "/roles"), adminToken,
				Map.of("roleIds", List.of(roleId("SUPER_ADMIN"))))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
		authed(patch("/api/v1/admin/users/" + superAdmin.getId() + "/deactivate"), adminToken)
				.andExpect(status().isForbidden());
		authed(delete("/api/v1/admin/users/" + superAdmin.getId() + "/sessions"), adminToken)
				.andExpect(status().isForbidden());
		send(put("/api/v1/admin/users/" + agent.getId() + "/permissions"), adminToken, Map.of("permissions",
				List.of(Map.of("permissionId", permissionId("USER_PRIVILEGED_MANAGE"), "effect", "ALLOW"))))
				.andExpect(status().isForbidden());
		send(post("/api/v1/admin/roles"), adminToken, Map.of("name", "SNEAKY",
				"permissionIds", List.of(permissionId("USER_PRIVILEGED_MANAGE"))))
				.andExpect(status().isForbidden());
		send(put("/api/v1/admin/roles/" + roleId("SUPER_ADMIN") + "/permissions"), adminToken,
				Map.of("permissionIds", List.of(permissionId("USER_VIEW"))))
				.andExpect(status().isForbidden());

		// Denials are audited even though the request rolled back.
		assertThat(countRows("audit_logs where action = 'PERMISSION_DENIED' and actor_user_id = " + admin.getId()))
				.isGreaterThanOrEqualTo(6);
		// And nothing changed.
		authed(get("/api/v1/auth/me"), tokenOf("agent@company.com"))
				.andExpect(jsonPath("$.data.roles").value(Matchers.contains("SALES_AGENT")));
	}

	@Test
	void nobodyChangesTheirOwnRolesPermissionsOrStatus() throws Exception {
		send(put("/api/v1/admin/users/" + admin.getId() + "/roles"), adminToken,
				Map.of("roleIds", List.of(roleId("ADMIN"), roleId("FINANCE_MANAGER"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.message").value("You cannot change your own roles"));
		send(put("/api/v1/admin/users/" + superAdmin.getId() + "/permissions"), superToken,
				Map.of("permissions", List.of()))
				.andExpect(status().isForbidden());
		authed(patch("/api/v1/admin/users/" + superAdmin.getId() + "/deactivate"), superToken)
				.andExpect(status().isForbidden());
	}

	@Test
	void youCannotGrantMoreThanYouHold() throws Exception {
		// The finance manager gets user-admin rights, but only holds PAYMENT_* at BRANCH scope.
		AppUser finance = createBackOfficeUser("finance@company.com", "FINANCE_MANAGER", false);
		for (String code : List.of("USER_VIEW", "USER_PERMISSION_ASSIGN")) {
			addOverride(finance, code, PermissionEffect.ALLOW);
		}
		String financeToken = tokenOf("finance@company.com");

		send(put("/api/v1/admin/users/" + agent.getId() + "/permissions"), financeToken, Map.of("permissions",
				List.of(Map.of("permissionId", permissionId("PAYMENT_REFUND"), "effect", "ALLOW", "scope", "ALL"))))
				.andExpect(status().isForbidden());
		send(put("/api/v1/admin/users/" + agent.getId() + "/permissions"), financeToken, Map.of("permissions",
				List.of(Map.of("permissionId", permissionId("PAYMENT_REFUND"), "effect", "ALLOW", "scope", "BRANCH"))))
				.andExpect(status().isOk());
	}

	@Test
	void rolesAndPermissionsRespectUserTypes() throws Exception {
		send(put("/api/v1/admin/users/" + agent.getId() + "/roles"), adminToken,
				Map.of("roleIds", List.of(roleId("CUSTOMER"))))
				.andExpect(status().isBadRequest());

		registerVerified("john@example.com", PASSWORD);
		AppUser john = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow();
		send(put("/api/v1/admin/users/" + john.getId() + "/roles"), adminToken,
				Map.of("roleIds", List.of(roleId("SALES_AGENT"))))
				.andExpect(status().isBadRequest());
		send(put("/api/v1/admin/users/" + john.getId() + "/permissions"), adminToken, Map.of("permissions",
				List.of(Map.of("permissionId", permissionId("USER_VIEW"), "effect", "ALLOW"))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.message").value(Matchers.containsString("administrative")));
	}

	@Test
	void theLastActiveSuperAdminCannotBeDisabled() throws Exception {
		// Someone with privileged-manage rights who is not a SUPER_ADMIN themselves.
		send(put("/api/v1/admin/users/" + admin.getId() + "/permissions"), superToken, Map.of("permissions",
				List.of(Map.of("permissionId", permissionId("USER_PRIVILEGED_MANAGE"), "effect", "ALLOW"))))
				.andExpect(status().isOk());

		authed(patch("/api/v1/admin/users/" + superAdmin.getId() + "/deactivate"), adminToken)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.message").value(Matchers.containsString("last active SUPER_ADMIN")));
		send(put("/api/v1/admin/users/" + superAdmin.getId() + "/roles"), adminToken, Map.of("roleIds", List.of()))
				.andExpect(status().isConflict());
	}

	// ------------------------------------------------------------------
	// Account status
	// ------------------------------------------------------------------

	@Test
	void statusChangesTakeEffectImmediately() throws Exception {
		String agentToken = tokenOf("agent@company.com");
		String path = "/api/v1/admin/users/" + agent.getId();

		authed(patch(path + "/deactivate"), adminToken).andExpect(jsonPath("$.data.status").value("INACTIVE"));
		authed(get("/api/v1/auth/me"), agentToken).andExpect(status().isUnauthorized());
		login("/api/v1/auth/backoffice/login", "agent@company.com", PASSWORD)
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ACCOUNT_INACTIVE"));

		authed(patch(path + "/activate"), adminToken).andExpect(jsonPath("$.data.status").value("ACTIVE"));
		tokenOf("agent@company.com");

		authed(patch(path + "/lock"), adminToken).andExpect(jsonPath("$.data.status").value("LOCKED"));
		login("/api/v1/auth/backoffice/login", "agent@company.com", PASSWORD)
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ACCOUNT_LOCKED"));
		authed(patch(path + "/activate"), adminToken).andExpect(status().isConflict());
		authed(patch(path + "/unlock"), adminToken).andExpect(jsonPath("$.data.status").value("ACTIVE"));
		tokenOf("agent@company.com");

		assertThat(countRows("audit_logs where action in ('USER_DEACTIVATED','USER_ACTIVATED','USER_LOCKED','USER_UNLOCKED')"
				+ " and actor_user_id = " + admin.getId())).isEqualTo(4);
	}

	@Test
	void unlockLiftsABruteForceLock() throws Exception {
		agent.setLockedUntil(Instant.now().plusSeconds(600));
		userRepository.save(agent);
		login("/api/v1/auth/backoffice/login", "agent@company.com", PASSWORD).andExpect(status().isForbidden());

		authed(patch("/api/v1/admin/users/" + agent.getId() + "/unlock"), adminToken).andExpect(status().isOk());
		tokenOf("agent@company.com");
	}

	@Test
	void softDeletedUsersDisappearButHistoryRemains() throws Exception {
		authed(delete("/api/v1/admin/users/" + agent.getId()), adminToken).andExpect(status().isOk());

		login("/api/v1/auth/backoffice/login", "agent@company.com", PASSWORD).andExpect(status().isUnauthorized());
		authed(get("/api/v1/admin/users").param("search", "agent@"), adminToken)
				.andExpect(jsonPath("$.data.totalElements").value(0));
		authed(get("/api/v1/admin/users").param("status", "DELETED"), adminToken)
				.andExpect(jsonPath("$.data.content[0].email").value("agent@company.com"));
		authed(patch("/api/v1/admin/users/" + agent.getId() + "/activate"), adminToken)
				.andExpect(status().isNotFound());
		assertThat(userRepository.findById(agent.getId()).orElseThrow().getDeletedAt()).isNotNull();
	}

	// ------------------------------------------------------------------
	// Access changes apply immediately (cache eviction)
	// ------------------------------------------------------------------

	@Test
	void userLevelGrantsAndDenialsApplyOnTheNextRequest() throws Exception {
		String agentToken = tokenOf("agent@company.com");
		authed(get("/api/v1/test/reports"), agentToken).andExpect(status().isForbidden());

		String path = "/api/v1/admin/users/" + agent.getId() + "/permissions";
		send(put(path), adminToken, Map.of("permissions", List.of(
				Map.of("permissionId", permissionId("REPORT_VIEW"), "effect", "ALLOW"),
				Map.of("permissionId", permissionId("LEAD_VIEW"), "effect", "DENY"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.overrides.length()").value(2))
				.andExpect(jsonPath("$.data.effectivePermissions").value(Matchers.not(Matchers.hasItem("LEAD_VIEW"))));
		authed(get("/api/v1/test/reports"), agentToken).andExpect(status().isOk());

		send(put(path), adminToken, Map.of("permissions", List.of())).andExpect(status().isOk());
		authed(get("/api/v1/test/reports"), agentToken).andExpect(status().isForbidden());
		assertThat(countRows("audit_logs where action = 'PERMISSION_REVOKED'")).isEqualTo(2);
	}

	@Test
	void roleChangesApplyToEveryHolderImmediately() throws Exception {
		String agentToken = tokenOf("agent@company.com");
		authed(get("/api/v1/test/reports"), agentToken).andExpect(status().isForbidden());

		send(put("/api/v1/admin/roles/" + roleId("SALES_AGENT") + "/permissions"), adminToken, Map.of(
				"permissions", List.of(
						Map.of("permissionId", permissionId("LEAD_VIEW"), "scope", "OWN"),
						Map.of("permissionId", permissionId("REPORT_VIEW"), "scope", "OWN"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.permissions.length()").value(2));
		authed(get("/api/v1/test/reports"), agentToken).andExpect(status().isOk());

		send(put("/api/v1/admin/users/" + agent.getId() + "/roles"), adminToken,
				Map.of("roleIds", List.of(roleId("SALES_MANAGER"))))
				.andExpect(jsonPath("$.data.roles[0].name").value("SALES_MANAGER"));
		authed(get("/api/v1/auth/me"), agentToken).andExpect(jsonPath("$.data.scopes.LEAD_VIEW").value("TEAM"));
	}

	// ------------------------------------------------------------------
	// Roles & permissions catalogue
	// ------------------------------------------------------------------

	@Test
	void roleLifecycle() throws Exception {
		ResultActions created = send(post("/api/v1/admin/roles"), adminToken, Map.of(
				"name", "REGIONAL_SALES_HEAD", "description", "Regional head",
				"permissions", List.of(Map.of("permissionId", permissionId("LEAD_VIEW"), "scope", "BRANCH"))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.permissions[0].scope").value("BRANCH"))
				.andExpect(jsonPath("$.data.systemRole").value(false));
		long id = id(created);

		send(post("/api/v1/admin/roles"), adminToken, Map.of("name", "REGIONAL_SALES_HEAD"))
				.andExpect(status().isConflict());
		send(post("/api/v1/admin/roles"), adminToken, Map.of("name", "lower case"))
				.andExpect(status().isBadRequest());
		send(put("/api/v1/admin/roles/" + roleId("SALES_AGENT")), adminToken,
				Map.of("name", "RENAMED", "status", "ACTIVE"))
				.andExpect(status().isConflict());
		authed(delete("/api/v1/admin/roles/" + roleId("SALES_AGENT")), adminToken).andExpect(status().isConflict());

		send(put("/api/v1/admin/users/" + agent.getId() + "/roles"), adminToken, Map.of("roleIds", List.of(id)));
		authed(delete("/api/v1/admin/roles/" + id), adminToken)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.message").value(Matchers.containsString("assigned to 1")));
		send(put("/api/v1/admin/users/" + agent.getId() + "/roles"), adminToken,
				Map.of("roleIds", List.of(roleId("SALES_AGENT"))));
		authed(delete("/api/v1/admin/roles/" + id), adminToken).andExpect(status().isOk());

		authed(get("/api/v1/admin/roles"), adminToken)
				.andExpect(jsonPath("$.data[?(@.name == 'SUPER_ADMIN')].privileged").value(Matchers.contains(true)))
				.andExpect(jsonPath("$.data[?(@.name == 'REGIONAL_SALES_HEAD')]").isEmpty());
	}

	@Test
	void permissionCatalogue() throws Exception {
		authed(get("/api/v1/admin/permissions"), adminToken)
				.andExpect(jsonPath("$.data.LEAD[*].code").value(Matchers.hasItems("LEAD_VIEW", "LEAD_DELETE")))
				.andExpect(jsonPath("$.data.USER").isArray());

		send(post("/api/v1/admin/permissions"), adminToken, Map.of(
				"code", "LEAD_EXPORT", "name", "Export leads", "module", "LEAD", "action", "EXPORT"))
				.andExpect(status().isCreated());
		// SUPER_ADMIN keeps "everything" automatically.
		authed(get("/api/v1/auth/me"), superToken)
				.andExpect(jsonPath("$.data.permissions").value(Matchers.hasItem("LEAD_EXPORT")));

		// Disabling a permission removes it from everyone at once...
		String agentToken = tokenOf("agent@company.com");
		send(put("/api/v1/admin/permissions/" + permissionId("PROPERTY_VIEW")), adminToken,
				Map.of("name", "View properties", "status", "INACTIVE"))
				.andExpect(status().isOk());
		authed(get("/api/v1/auth/me"), agentToken)
				.andExpect(jsonPath("$.data.permissions").value(Matchers.not(Matchers.hasItem("PROPERTY_VIEW"))));
		// ...so only someone who holds it may do that.
		send(put("/api/v1/admin/permissions/" + permissionId("USER_PRIVILEGED_MANAGE")), adminToken,
				Map.of("name", "x", "status", "INACTIVE"))
				.andExpect(status().isForbidden());
	}

	// ------------------------------------------------------------------
	// Listing, sessions, audit
	// ------------------------------------------------------------------

	@Test
	void userListSupportsSearchFiltersPagingAndSafeSorting() throws Exception {
		registerVerified("john@example.com", PASSWORD);

		authed(get("/api/v1/admin/users").param("size", "2").param("sort", "email,asc"), adminToken)
				.andExpect(jsonPath("$.data.totalElements").value(4))
				.andExpect(jsonPath("$.data.totalPages").value(2))
				.andExpect(jsonPath("$.data.content[0].email").value("admin@company.com"));
		authed(get("/api/v1/admin/users").param("userType", "CUSTOMER"), adminToken)
				.andExpect(jsonPath("$.data.content[*].email").value(Matchers.contains("john@example.com")));
		authed(get("/api/v1/admin/users").param("roleId", String.valueOf(roleId("SALES_AGENT"))), adminToken)
				.andExpect(jsonPath("$.data.content[*].email").value(Matchers.contains("agent@company.com")));
		authed(get("/api/v1/admin/users").param("search", "SUP"), adminToken)
				.andExpect(jsonPath("$.data.content[*].email").value(Matchers.contains("super@company.com")));
		authed(get("/api/v1/admin/users").param("search", "%"), adminToken)
				.andExpect(jsonPath("$.data.totalElements").value(0));

		authed(get("/api/v1/admin/users").param("sort", "passwordHash"), adminToken)
				.andExpect(status().isBadRequest());
		authed(get("/api/v1/admin/users").param("size", "1000"), adminToken).andExpect(status().isBadRequest());
		authed(get("/api/v1/admin/users").param("status", "BOGUS"), adminToken).andExpect(status().isBadRequest());
	}

	@Test
	void adminsSeeAndRevokeSessionsAndReadTheAuditTrail() throws Exception {
		String agentToken = tokenOf("agent@company.com");
		login("/api/v1/auth/backoffice/login", "agent@company.com", "Wrong-Password1");

		String sessions = authed(get("/api/v1/admin/users/" + agent.getId() + "/sessions"), adminToken)
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String sessionId = JsonPath.read(sessions, "$.data[0].id");

		authed(delete("/api/v1/admin/users/" + agent.getId() + "/sessions/" + sessionId), adminToken)
				.andExpect(status().isOk());
		authed(get("/api/v1/auth/me"), agentToken).andExpect(status().isUnauthorized());

		authed(get("/api/v1/admin/users/" + agent.getId() + "/login-history"), adminToken)
				.andExpect(jsonPath("$.data.content[0].success").value(false))
				.andExpect(jsonPath("$.data.content[0].failureReason").value("BAD_PASSWORD"));
		authed(get("/api/v1/admin/security/login-attempts").param("success", "false"), adminToken)
				.andExpect(jsonPath("$.data.totalElements").value(1));
		authed(get("/api/v1/admin/audit-logs").param("action", "SESSION_REVOKED"), adminToken)
				.andExpect(jsonPath("$.data.content[0].actorUserId").value(admin.getId()))
				.andExpect(jsonPath("$.data.content[0].newValue.userId").value(agent.getId()));
		authed(get("/api/v1/admin/sessions").param("active", "false"), adminToken)
				.andExpect(jsonPath("$.data.content[?(@.revokeReason == 'ADMIN_ACTION')]").isNotEmpty());

		// Audit and security views are admin-only.
		authed(get("/api/v1/admin/audit-logs"), tokenOf("agent@company.com")).andExpect(status().isForbidden());
		assertThat(userRepository.findById(agent.getId()).orElseThrow().getStatus()).isEqualTo(UserStatus.ACTIVE);
	}

	@Test
	void adminsCannotMoveThemselvesIntoAnotherBranch() throws Exception {
		long branchId = id(send(post("/api/v1/admin/branches"), adminToken, Map.of("code", "MUM", "name", "Mumbai")));
		send(put("/api/v1/admin/users/" + admin.getId()), adminToken, Map.of("firstName", "Admin", "branchId", branchId))
				.andExpect(status().isForbidden());
		send(put("/api/v1/admin/users/" + admin.getId()), adminToken, Map.of("firstName", "Renamed"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.user.firstName").value("Renamed"));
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

	private String tokenOf(String email) throws Exception {
		return accessToken(backOfficeLogin(email, PASSWORD));
	}

	private long roleId(String name) {
		return roleRepository.findByName(name).orElseThrow().getId();
	}

	private long permissionId(String code) {
		return permissionRepository.findByCode(code).orElseThrow().getId();
	}
}
