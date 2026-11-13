package com.miniGaj.com.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.web.util.UriComponentsBuilder;

import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.google.GoogleIdentity;
import com.miniGaj.com.iam.google.OAuthStateCodec;
import com.miniGaj.com.iam.support.IamIntegrationTest;

import jakarta.servlet.http.Cookie;

/** Google sign-in through the real controller, state cookie, redirects and account rules. */
class GoogleLoginIntegrationTest extends IamIntegrationTest {

	private static final String COOKIE = "mg_google_state";
	private static final GoogleIdentity JOHN = new GoogleIdentity("google-sub-john", "john@gmail.com", "John", "Doe");

	/** What the browser holds after GET /google: the Google URL's params and our state cookie. */
	private record Started(String state, String nonce, String codeChallenge, String cookie) {
	}

	// ------------------------------------------------------------------
	// Happy paths
	// ------------------------------------------------------------------

	@Test
	void startRedirectsToGoogleWithStateNonceAndPkce() throws Exception {
		var result = mvc.perform(get("/api/v1/auth/google")).andExpect(status().isFound()).andReturn();
		Map<String, String> params = query(result.getResponse().getRedirectedUrl());

		assertThat(result.getResponse().getRedirectedUrl()).startsWith("https://accounts.google.com/o/oauth2/v2/auth?");
		assertThat(params).containsEntry("client_id", "test-client-id")
				.containsEntry("response_type", "code")
				.containsEntry("code_challenge_method", "S256")
				.containsEntry("scope", "openid email profile")
				.containsKeys("state", "nonce", "code_challenge");
		assertThat(result.getResponse().getHeader("Set-Cookie"))
				.startsWith(COOKIE + "=").contains("HttpOnly").contains("SameSite=Lax").contains("Path=/api/v1/auth/google");
	}

	@Test
	void firstGoogleSignInCreatesAVerifiedCustomerWithoutAPassword() throws Exception {
		google.willReturn(JOHN);
		Started started = start();
		String redirect = callback("auth-code-1", started.state(), started.cookie());

		assertThat(redirect).startsWith("http://localhost:3000/auth/google#code=");
		// Our server sent Google the PKCE verifier matching the challenge, and checks the nonce it issued.
		assertThat(google.lastCode()).isEqualTo("auth-code-1");
		assertThat(OAuthStateCodec.codeChallenge(google.lastCodeVerifier())).isEqualTo(started.codeChallenge());
		assertThat(google.lastNonce()).isEqualTo(started.nonce());

		String tokens = exchange(fragment(redirect, "code")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.user.userType").value("CUSTOMER"))
				.andReturn().getResponse().getContentAsString();
		authed(get("/api/v1/auth/me"), accessToken(tokens))
				.andExpect(jsonPath("$.data.email").value("john@gmail.com"))
				.andExpect(jsonPath("$.data.firstName").value("John"))
				.andExpect(jsonPath("$.data.emailVerified").value(true))
				.andExpect(jsonPath("$.data.roles[0]").value("CUSTOMER"));

		AppUser john = user("john@gmail.com");
		assertThat(john.getPasswordHash()).isNull();
		assertThat(countRows("oauth_accounts where provider_user_id = 'google-sub-john'")).isEqualTo(1);
		assertThat(countRows("user_sessions where login_method = 'GOOGLE'")).isEqualTo(1);
	}

	@Test
	void returningUserIsFoundByGoogleIdEvenIfTheirEmailChanged() throws Exception {
		google.willReturn(JOHN);
		signInWithGoogle();
		google.willReturn(new GoogleIdentity("google-sub-john", "john.doe@gmail.com", "John", "Doe"));
		signInWithGoogle();

		assertThat(userRepository.count()).isEqualTo(1);
		assertThat(countRows("oauth_accounts where provider_email = 'john.doe@gmail.com'")).isEqualTo(1);
	}

	@Test
	void existingVerifiedCustomerIsLinkedAndKeepsTheirPassword() throws Exception {
		registerVerified("john@gmail.com", PASSWORD);
		google.willReturn(JOHN);
		signInWithGoogle();

		assertThat(userRepository.count()).isEqualTo(1);
		assertThat(countRows("audit_logs where action = 'OAUTH_ACCOUNT_LINKED'")).isEqualTo(1);
		customerLogin("john@gmail.com", PASSWORD); // password login still works
	}

	@Test
	void unverifiedPreRegisteredAccountIsClaimedFromWhoeverCreatedIt() throws Exception {
		// An attacker registers the victim's email with their own password but cannot verify it...
		register("john@gmail.com", PASSWORD);
		AppUser squatted = user("john@gmail.com");
		squatted.setEmailVerified(true); // let the attacker get a session for this scenario
		userRepository.save(squatted);
		String attackerSession = accessToken(customerLogin("john@gmail.com", PASSWORD));
		squatted = user("john@gmail.com");
		squatted.setEmailVerified(false);
		userRepository.save(squatted);

		// ...then the real owner signs in with Google.
		google.willReturn(JOHN);
		signInWithGoogle();

		AppUser claimed = user("john@gmail.com");
		assertThat(claimed.getPasswordHash()).as("attacker's password removed").isNull();
		assertThat(claimed.isEmailVerified()).isTrue();
		authed(get("/api/v1/auth/me"), attackerSession).andExpect(status().isUnauthorized());
		login("/api/v1/auth/login", "john@gmail.com", PASSWORD).andExpect(status().isUnauthorized());
	}

	// ------------------------------------------------------------------
	// Refusals
	// ------------------------------------------------------------------

	@Test
	void backOfficeAccountsCanNeverSignInWithGoogle() throws Exception {
		createBackOfficeUser("admin@gmail.com", "ADMIN", false);
		google.willReturn(new GoogleIdentity("google-sub-admin", "admin@gmail.com", "Ad", "Min"));

		Started started = start();
		assertThat(callback("code", started.state(), started.cookie()))
				.isEqualTo("http://localhost:3000/auth/google#error=GOOGLE_ACCOUNT_NOT_ALLOWED");
		assertThat(countRows("oauth_accounts")).isZero();
	}

	@Test
	void inactiveCustomersAreRefused() throws Exception {
		registerVerified("john@gmail.com", PASSWORD);
		AppUser john = user("john@gmail.com");
		john.setStatus(UserStatus.INACTIVE);
		userRepository.save(john);
		google.willReturn(JOHN);

		Started started = start();
		assertThat(callback("code", started.state(), started.cookie())).endsWith("#error=ACCOUNT_INACTIVE");
		assertThat(countRows("oauth_accounts")).as("nothing linked").isZero();
	}

	@Test
	void forgedMissingOrMismatchedStateIsRejectedBeforeCallingGoogle() throws Exception {
		google.willReturn(JOHN);
		Started started = start();
		String forged = started.cookie().substring(0, started.cookie().length() - 2) + "xx";

		assertThat(callback("code", "attacker-state", started.cookie())).endsWith("#error=OAUTH_STATE_INVALID");
		assertThat(callback("code", started.state(), null)).endsWith("#error=OAUTH_STATE_INVALID");
		assertThat(callback("code", started.state(), forged)).endsWith("#error=OAUTH_STATE_INVALID");
		assertThat(google.calls()).isZero();
	}

	@Test
	void cancelledAndFailedGoogleSignInsRedirectWithAnError() throws Exception {
		Started started = start();
		String cancelled = mvc.perform(get("/api/v1/auth/google/callback").param("error", "access_denied")
				.cookie(new Cookie(COOKIE, started.cookie()))).andReturn().getResponse().getRedirectedUrl();
		assertThat(cancelled).endsWith("#error=GOOGLE_LOGIN_CANCELLED");

		google.willFail();
		Started again = start();
		assertThat(callback("bad-code", again.state(), again.cookie())).endsWith("#error=GOOGLE_LOGIN_FAILED");
		assertThat(userRepository.count()).isZero();
	}

	@Test
	void loginCodeIsSingleUseAndShortLived() throws Exception {
		google.willReturn(JOHN);
		Started started = start();
		String code = fragment(callback("code", started.state(), started.cookie()), "code");

		exchange(code).andExpect(status().isOk());
		exchange(code).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("GOOGLE_LOGIN_CODE_INVALID"));
		exchange("made-up").andExpect(status().isBadRequest());

		Started second = start();
		String expiring = fragment(callback("code", second.state(), second.cookie()), "code");
		jdbc.update("update mg_spe_test.oauth_login_codes set expires_at = now() - interval '1 second'");
		exchange(expiring).andExpect(status().isBadRequest());
	}

	@Test
	void stateCookieIsSingleUse() throws Exception {
		google.willReturn(JOHN);
		Started started = start();
		var response = mvc.perform(get("/api/v1/auth/google/callback").param("code", "c").param("state", started.state())
				.cookie(new Cookie(COOKIE, started.cookie()))).andReturn().getResponse();
		assertThat(response.getHeader("Set-Cookie")).startsWith(COOKIE + "=;").contains("Max-Age=0");
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private Started start() throws Exception {
		var response = mvc.perform(get("/api/v1/auth/google")).andExpect(status().isFound()).andReturn().getResponse();
		Map<String, String> params = query(response.getRedirectedUrl());
		String setCookie = response.getHeader("Set-Cookie");
		String cookie = setCookie.substring(COOKIE.length() + 1, setCookie.indexOf(';'));
		return new Started(params.get("state"), params.get("nonce"), params.get("code_challenge"), cookie);
	}

	private String callback(String code, String state, String cookie) throws Exception {
		var request = get("/api/v1/auth/google/callback").param("code", code).param("state", state);
		if (cookie != null) {
			request.cookie(new Cookie(COOKIE, cookie));
		}
		return mvc.perform(request).andExpect(status().isFound()).andReturn().getResponse().getRedirectedUrl();
	}

	private org.springframework.test.web.servlet.ResultActions exchange(String code) throws Exception {
		return postJson("/api/v1/auth/google/exchange", Map.of("code", code, "deviceName", "test browser"));
	}

	private void signInWithGoogle() throws Exception {
		Started started = start();
		exchange(fragment(callback("code", started.state(), started.cookie()), "code")).andExpect(status().isOk());
	}

	private static String fragment(String url, String key) {
		String fragment = url.substring(url.indexOf('#') + 1);
		assertThat(fragment).startsWith(key + "=");
		return URLDecoder.decode(fragment.substring(key.length() + 1), StandardCharsets.UTF_8);
	}

	private static Map<String, String> query(String url) {
		return UriComponentsBuilder.fromUriString(url).build().getQueryParams().toSingleValueMap().entrySet().stream()
				.collect(java.util.stream.Collectors.toMap(Map.Entry::getKey,
						e -> URLDecoder.decode(e.getValue(), StandardCharsets.UTF_8)));
	}

	private AppUser user(String email) {
		return userRepository.findByEmailIgnoreCase(email).orElseThrow();
	}
}
