package com.miniGaj.com.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.PermissionEffect;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.mail.EmailMessage;
import com.miniGaj.com.iam.security.JwtService;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/** Registration, login, tokens, sessions and password change through the real stack. */
class AuthFlowIntegrationTest extends IamIntegrationTest {

	// ------------------------------------------------------------------
	// Registration
	// ------------------------------------------------------------------

	@Test
	void registrationCreatesUnverifiedCustomerWithOnlyTheCustomerRole() throws Exception {
		register("john@example.com", PASSWORD)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("Registration successful. Please verify your email."));

		AppUser user = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow();
		assertThat(user.getUserType()).isEqualTo(UserType.CUSTOMER);
		assertThat(user.getPasswordHash()).startsWith("{argon2}").doesNotContain(PASSWORD);
		assertThat(user.isEmailVerified()).isFalse();

		login("/api/v1/auth/login", "john@example.com", PASSWORD)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("EMAIL_NOT_VERIFIED"));

		verifyEmailOf("john@example.com");
		String token = accessToken(customerLogin("john@example.com", PASSWORD));
		authed(get("/api/v1/auth/me"), token)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.userType").value("CUSTOMER"))
				.andExpect(jsonPath("$.data.emailVerified").value(true))
				.andExpect(jsonPath("$.data.roles").value(Matchers.contains("CUSTOMER")))
				.andExpect(jsonPath("$.data.permissions").value(Matchers.hasItem("PROPERTY_VIEW")))
				.andExpect(jsonPath("$.data.permissions").value(Matchers.not(Matchers.hasItem("USER_CREATE"))))
				.andExpect(jsonPath("$.data.scopes.PROPERTY_FAVORITE").value("OWN"));
	}

	@Test
	void duplicateEmailIsRejectedCaseInsensitively() throws Exception {
		register("john@example.com", PASSWORD).andExpect(status().isCreated());
		register("JOHN@Example.com", PASSWORD)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.code").value("DUPLICATE_EMAIL"));
	}

	@Test
	void weakPasswordAndInvalidInputAreRejected() throws Exception {
		register("john@example.com", "weak")
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.error.code").value("WEAK_PASSWORD"))
				.andExpect(jsonPath("$.error.details").isArray());
		register("not-an-email", PASSWORD)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.error.details[0].field").value("email"));
		assertThat(userRepository.count()).isZero();
		// Rolled back, so no verification email went out for a token that does not exist.
		assertThat(emails.sentTo("john@example.com", EmailMessage.Kind.EMAIL_VERIFICATION))
				.isEmpty();
	}

	@Test
	void registrationIgnoresAttemptsToChooseRoleOrUserType() throws Exception {
		Map<String, Object> body = registration("evil@example.com", PASSWORD);
		body.put("userType", "BACK_OFFICE");
		body.put("roles", List.of("SUPER_ADMIN"));
		postJson("/api/v1/auth/customer/register", body).andExpect(status().isCreated());

		AppUser user = userRepository.findByEmailIgnoreCase("evil@example.com").orElseThrow();
		assertThat(user.getUserType()).isEqualTo(UserType.CUSTOMER);
		assertThat(userRoleRepository.findByUserIdWithRole(user.getId()))
				.extracting(ur -> ur.getRole().getName()).containsExactly("CUSTOMER");
	}

	// ------------------------------------------------------------------
	// Login & lockout
	// ------------------------------------------------------------------

	@Test
	void wrongPasswordAndUnknownEmailGiveTheSameAnswer() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		login("/api/v1/auth/login", "john@example.com", "Wrong-Password1")
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
		login("/api/v1/auth/login", "nobody@example.com", PASSWORD)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
	}

	@Test
	void repeatedFailuresLockTheAccountTemporarily() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		int max = properties.lockout().maxFailedAttempts();
		for (int i = 0; i < max; i++) {
			login("/api/v1/auth/login", "john@example.com", "Wrong-Password1").andExpect(status().isUnauthorized());
		}
		// Even the right password is refused while locked.
		login("/api/v1/auth/login", "john@example.com", PASSWORD)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("ACCOUNT_LOCKED"));

		AppUser user = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow();
		assertThat(user.getLockedUntil()).isNotNull();
		assertThat(countRows("login_attempts where success = false")).isEqualTo(max + 1);
		assertThat(countRows("audit_logs where action = 'USER_LOCKED'")).isEqualTo(1);
	}

	@Test
	void customerAndBackOfficeLoginsAreSeparate() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		createBackOfficeUser("rahul@company.com", "SALES_AGENT", false);

		login("/api/v1/auth/backoffice/login", "john@example.com", PASSWORD)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
		login("/api/v1/auth/login", "rahul@company.com", PASSWORD)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
		login("/api/v1/auth/backoffice/login", "rahul@company.com", PASSWORD)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.data.expiresIn").value(900))
				.andExpect(jsonPath("$.data.user.userType").value("BACK_OFFICE"))
				.andExpect(jsonPath("$.data.user.roles").value(Matchers.contains("SALES_AGENT")));
	}

	@Test
	void inactiveAccountCannotLogInAndExistingTokensStopWorking() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		String token = accessToken(customerLogin("john@example.com", PASSWORD));

		AppUser user = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow();
		user.setStatus(UserStatus.INACTIVE);
		userRepository.save(user);

		authed(get("/api/v1/auth/me"), token)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("ACCOUNT_INACTIVE"));
		login("/api/v1/auth/login", "john@example.com", PASSWORD)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("ACCOUNT_INACTIVE"));
	}

	// ------------------------------------------------------------------
	// Tokens
	// ------------------------------------------------------------------

	@Test
	void missingInvalidAndExpiredTokensAreRejectedWith401() throws Exception {
		mvc.perform(get("/api/v1/auth/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
		authed(get("/api/v1/auth/me"), "not-a-jwt")
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));

		register("john@example.com", PASSWORD);
		AppUser user = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow();
		JwtService pastIssuer = new JwtService(properties, Clock.offset(Clock.systemUTC(), Duration.ofHours(-1)));
		authed(get("/api/v1/auth/me"), pastIssuer.issueAccessToken(user, UUID.randomUUID()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("TOKEN_EXPIRED"));
	}

	@Test
	void refreshRotatesTokensAndReuseRevokesTheSession() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		String first = customerLogin("john@example.com", PASSWORD);
		String refresh1 = refreshToken(first);

		String second = refresh(refresh1).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		String refresh2 = refreshToken(second);
		String access2 = accessToken(second);
		assertThat(refresh2).isNotEqualTo(refresh1);
		authed(get("/api/v1/auth/me"), access2).andExpect(status().isOk());

		// Replaying the rotated token = theft signal: refused, and the whole session dies.
		refresh(refresh1)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("REFRESH_TOKEN_INVALID"));
		refresh(refresh2).andExpect(status().isUnauthorized());
		authed(get("/api/v1/auth/me"), access2)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("SESSION_REVOKED"));
		assertThat(countRows("audit_logs where action = 'TOKEN_REUSE_DETECTED'")).isEqualTo(1);
	}

	// ------------------------------------------------------------------
	// Logout & sessions
	// ------------------------------------------------------------------

	@Test
	void logoutRevokesOnlyTheCurrentSession() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		String laptop = customerLogin("john@example.com", PASSWORD);
		String phone = customerLogin("john@example.com", PASSWORD);

		authed(post("/api/v1/auth/logout"), accessToken(laptop)).andExpect(status().isOk());

		authed(get("/api/v1/auth/me"), accessToken(laptop))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("SESSION_REVOKED"));
		refresh(refreshToken(laptop)).andExpect(status().isUnauthorized());
		authed(get("/api/v1/auth/me"), accessToken(phone)).andExpect(status().isOk());
	}

	@Test
	void logoutAllRevokesEverySession() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		String laptop = customerLogin("john@example.com", PASSWORD);
		String phone = customerLogin("john@example.com", PASSWORD);

		authed(post("/api/v1/auth/logout-all"), accessToken(laptop)).andExpect(status().isOk());

		authed(get("/api/v1/auth/me"), accessToken(laptop)).andExpect(status().isUnauthorized());
		authed(get("/api/v1/auth/me"), accessToken(phone)).andExpect(status().isUnauthorized());
		refresh(refreshToken(phone)).andExpect(status().isUnauthorized());
	}

	@Test
	void usersSeeAndRevokeOnlyTheirOwnSessions() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		registerVerified("jane@example.com", PASSWORD);
		String laptop = customerLogin("john@example.com", PASSWORD);
		String phone = customerLogin("john@example.com", PASSWORD);
		String jane = customerLogin("jane@example.com", PASSWORD);

		authed(get("/api/v1/auth/sessions"), accessToken(laptop))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(2))
				.andExpect(jsonPath("$.data[?(@.current == true)].id").value(Matchers.contains(sessionId(laptop))));

		// Another user's session id behaves exactly like a non-existent one (no IDOR, no oracle).
		authed(delete("/api/v1/auth/sessions/" + sessionId(jane)), accessToken(laptop))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.error.code").value("SESSION_NOT_FOUND"));
		authed(delete("/api/v1/auth/sessions/" + UUID.randomUUID()), accessToken(laptop))
				.andExpect(status().isNotFound());
		authed(get("/api/v1/auth/me"), accessToken(jane)).andExpect(status().isOk());

		authed(delete("/api/v1/auth/sessions/" + sessionId(phone)), accessToken(laptop)).andExpect(status().isOk());
		authed(get("/api/v1/auth/me"), accessToken(phone)).andExpect(status().isUnauthorized());
	}

	// ------------------------------------------------------------------
	// Password change
	// ------------------------------------------------------------------

	@Test
	void forcedPasswordChangeBlocksEverythingElseUntilDone() throws Exception {
		createBackOfficeUser("admin@company.com", "ADMIN", true);
		String main = backOfficeLogin("admin@company.com", PASSWORD);
		String other = backOfficeLogin("admin@company.com", PASSWORD);
		assertThat((Boolean) JsonPath.read(main, "$.data.user.forcePasswordChange")).isTrue();

		authed(get("/api/v1/admin/users"), accessToken(main))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("PASSWORD_CHANGE_REQUIRED"));
		authed(get("/api/v1/auth/me"), accessToken(main)).andExpect(status().isOk());

		changePassword(accessToken(main), "Wrong-Password1", NEW_PASSWORD)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("CURRENT_PASSWORD_INCORRECT"));
		changePassword(accessToken(main), PASSWORD, PASSWORD)
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.error.code").value("PASSWORD_REUSED"));
		changePassword(accessToken(main), PASSWORD, NEW_PASSWORD).andExpect(status().isOk());

		// Gate lifted for this session (the ADMIN can use the admin API again), other devices signed out.
		authed(get("/api/v1/admin/users"), accessToken(main)).andExpect(status().isOk());
		authed(get("/api/v1/auth/me"), accessToken(other)).andExpect(status().isUnauthorized());
		login("/api/v1/auth/backoffice/login", "admin@company.com", PASSWORD).andExpect(status().isUnauthorized());
		login("/api/v1/auth/backoffice/login", "admin@company.com", NEW_PASSWORD).andExpect(status().isOk());
	}

	// ------------------------------------------------------------------
	// Effective permissions
	// ------------------------------------------------------------------

	@Test
	void userLevelDenyBeatsRolesAndAllowAddsPermissions() throws Exception {
		AppUser amit = createBackOfficeUser("amit@company.com", "SALES_AGENT", false);
		addOverride(amit, "LEAD_CREATE", PermissionEffect.DENY);
		addOverride(amit, "REPORT_VIEW", PermissionEffect.ALLOW);

		authed(get("/api/v1/auth/me"), accessToken(backOfficeLogin("amit@company.com", PASSWORD)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.permissions").value(Matchers.hasItems("PROPERTY_VIEW", "LEAD_VIEW", "REPORT_VIEW")))
				.andExpect(jsonPath("$.data.permissions").value(Matchers.not(Matchers.hasItem("LEAD_CREATE"))))
				.andExpect(jsonPath("$.data.scopes.LEAD_VIEW").value("OWN"));
	}

	// ------------------------------------------------------------------
	// Own profile
	// ------------------------------------------------------------------

	@Test
	void usersEditTheirOwnNameAndPhoneButNothingElse() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		String token = accessToken(customerLogin("john@example.com", PASSWORD));

		authed(put("/api/v1/auth/me").contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(Map.of(
				"firstName", "Johnny", "lastName", "Dee", "phone", "+919123456789",
				"email", "attacker@evil.com", "userType", "BACK_OFFICE", "roles", List.of("SUPER_ADMIN")))), token)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.firstName").value("Johnny"))
				.andExpect(jsonPath("$.data.phone").value("+919123456789"))
				.andExpect(jsonPath("$.data.email").value("john@example.com"))
				.andExpect(jsonPath("$.data.userType").value("CUSTOMER"))
				.andExpect(jsonPath("$.data.roles").value(Matchers.contains("CUSTOMER")));
		authed(put("/api/v1/auth/me").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("firstName", ""))), token)
				.andExpect(status().isBadRequest());
		assertThat(countRows("audit_logs where action = 'USER_UPDATED'")).isEqualTo(1);
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private ResultActions changePassword(String token, String current, String next) throws Exception {
		return authed(post("/api/v1/auth/password/change").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("currentPassword", current, "newPassword", next))), token);
	}

}
