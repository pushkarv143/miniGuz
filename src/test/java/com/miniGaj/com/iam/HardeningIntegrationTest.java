package com.miniGaj.com.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;

import com.miniGaj.com.iam.service.IamMaintenanceService;
import com.miniGaj.com.iam.support.IamIntegrationTest;

import jakarta.servlet.http.Cookie;

/** Refresh cookie + CSRF, CORS, security headers, API docs and data cleanup. */
class HardeningIntegrationTest extends IamIntegrationTest {

	private static final String COOKIE = "mg_refresh";

	@Autowired private IamMaintenanceService maintenanceService;

	// ------------------------------------------------------------------
	// Refresh token cookie
	// ------------------------------------------------------------------

	@Test
	void loginSetsAnHttpOnlyStrictRefreshCookieScopedToTheAuthApi() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		MockHttpServletResponse response = login("/api/v1/auth/login", "john@example.com", PASSWORD)
				.andExpect(status().isOk()).andReturn().getResponse();

		String setCookie = response.getHeader("Set-Cookie");
		assertThat(setCookie).startsWith(COOKIE + "=").contains("HttpOnly").contains("SameSite=Strict")
				.contains("Path=/api/v1/auth").contains("Max-Age=" + properties.jwt().refreshTokenTtl().toSeconds());
		assertThat(cookieValue(response)).isEqualTo(refreshToken(response.getContentAsString()));
	}

	@Test
	void browsersRefreshWithTheCookiePlusTheCsrfHeader() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		MockHttpServletResponse login = login("/api/v1/auth/login", "john@example.com", PASSWORD).andReturn().getResponse();
		Cookie cookie = new Cookie(COOKIE, cookieValue(login));

		// A forged cross-site request can carry the cookie but not a custom header.
		mvc.perform(post("/api/v1/auth/refresh").cookie(cookie))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("CSRF_HEADER_MISSING"));

		MockHttpServletResponse refreshed = mvc.perform(post("/api/v1/auth/refresh").cookie(cookie)
				.header("X-CSRF-Protection", "1"))
				.andExpect(status().isOk()).andReturn().getResponse();
		assertThat(cookieValue(refreshed)).as("rotated").isNotEqualTo(cookie.getValue());

		// The rotated-out cookie is now a reuse signal like any old refresh token.
		mvc.perform(post("/api/v1/auth/refresh").cookie(cookie).header("X-CSRF-Protection", "1"))
				.andExpect(status().isUnauthorized());
		mvc.perform(post("/api/v1/auth/refresh"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("REFRESH_TOKEN_INVALID"));
	}

	@Test
	void logoutClearsTheRefreshCookie() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		String token = accessToken(customerLogin("john@example.com", PASSWORD));
		String setCookie = authed(post("/api/v1/auth/logout"), token).andExpect(status().isOk())
				.andReturn().getResponse().getHeader("Set-Cookie");
		assertThat(setCookie).startsWith(COOKIE + "=;").contains("Max-Age=0").contains("Path=/api/v1/auth");
	}

	// ------------------------------------------------------------------
	// CORS & headers
	// ------------------------------------------------------------------

	@Test
	void onlyTheConfiguredFrontendsMayCallTheApiCrossOrigin() throws Exception {
		mvc.perform(options("/api/v1/auth/login")
				.header("Origin", "http://localhost:3000")
				.header("Access-Control-Request-Method", "POST")
				.header("Access-Control-Request-Headers", "content-type,x-csrf-protection"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"))
				.andExpect(header().string("Access-Control-Allow-Credentials", "true"));
		mvc.perform(options("/api/v1/admin/users")
				.header("Origin", "http://localhost:3001")
				.header("Access-Control-Request-Method", "GET")
				.header("Access-Control-Request-Headers", "authorization"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3001"));

		mvc.perform(options("/api/v1/auth/refresh")
				.header("Origin", "https://evil.example.com")
				.header("Access-Control-Request-Method", "POST")
				.header("Access-Control-Request-Headers", "x-csrf-protection"))
				.andExpect(status().isForbidden())
				.andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
	}

	@Test
	void apiResponsesCarrySecurityHeaders() throws Exception {
		mvc.perform(get("/api/v1/auth/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'; base-uri 'none'"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().string("X-Frame-Options", "DENY"))
				.andExpect(header().string("Referrer-Policy", "no-referrer"))
				.andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
	}

	// ------------------------------------------------------------------
	// API documentation
	// ------------------------------------------------------------------

	@Test
	void apiDocsStateTheRequiredPermissionOfEveryProtectedOperation() throws Exception {
		String docs = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		assertThat(docs)
				.contains("**Requires permission:** `USER_VIEW`")
				.contains("\"x-required-permission\":\"USER_CREATE\"")
				.contains("\"ErrorResponse\"")
				.contains("RATE_LIMITED")
				.contains("bearerAuth");
	}

	// ------------------------------------------------------------------
	// Maintenance
	// ------------------------------------------------------------------

	@Test
	void maintenancePurgesStaleSecurityDataButKeepsLiveDataAndAudit() throws Exception {
		registerVerified("old@example.com", PASSWORD);          // used verification token
		register("fresh@example.com", PASSWORD);                 // live verification token
		String session = customerLogin("old@example.com", PASSWORD);
		refresh(refreshToken(session));                          // one rotated refresh token
		authed(post("/api/v1/auth/logout"), accessToken(session)); // revoke the session
		login("/api/v1/auth/login", "old@example.com", "Wrong-Password1");

		// Age the "old" data beyond every retention period.
		jdbc.update("update mg_spe_test.email_verification_tokens set created_at = now() - interval '30 days'"
				+ " where used_at is not null");
		jdbc.update("update mg_spe_test.user_sessions set revoked_at = now() - interval '60 days'");
		jdbc.update("update mg_spe_test.login_attempts set created_at = now() - interval '400 days'");
		long auditBefore = countRows("audit_logs");

		Map<String, Integer> deleted = maintenanceService.purge();

		assertThat(deleted).containsEntry("EmailVerificationToken", 1).containsEntry("UserSession", 1)
				.containsEntry("RotatedRefreshToken", 1);
		assertThat(deleted.get("LoginAttempt")).isGreaterThanOrEqualTo(2);
		assertThat(countRows("email_verification_tokens")).as("live token kept").isEqualTo(1);
		assertThat(countRows("audit_logs")).as("audit is never purged").isEqualTo(auditBefore);
	}

	private static String cookieValue(MockHttpServletResponse response) {
		String setCookie = response.getHeader("Set-Cookie");
		return setCookie.substring(COOKIE.length() + 1, setCookie.indexOf(';'));
	}
}
