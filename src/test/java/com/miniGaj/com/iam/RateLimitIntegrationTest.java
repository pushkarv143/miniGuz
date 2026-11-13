package com.miniGaj.com.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import com.miniGaj.com.iam.mail.EmailMessage.Kind;
import com.miniGaj.com.iam.ratelimit.InMemoryRateLimiter;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/** Rate limiting switched on, with small limits so the tests stay fast. */
@TestPropertySource(properties = {
		"iam.rate-limit.enabled=true",
		"iam.rate-limit.rules.login=3/1m",
		"iam.rate-limit.rules.password-forgot=50/1m",
		"iam.rate-limit.rules.password-forgot-per-email=2/1h" })
class RateLimitIntegrationTest extends IamIntegrationTest {

	@Autowired private InMemoryRateLimiter rateLimiter;

	@BeforeEach
	void freshCounters() {
		rateLimiter.reset();
	}

	@Test
	void loginEndpointsAreThrottledPerClient() throws Exception {
		for (int i = 0; i < 3; i++) {
			login("/api/v1/auth/login", "nobody@example.com", "Wrong-Password1").andExpect(status().isUnauthorized());
		}
		login("/api/v1/auth/login", "nobody@example.com", "Wrong-Password1")
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.error.code").value("RATE_LIMITED"))
				.andExpect(header().string("Retry-After", org.hamcrest.Matchers.matchesPattern("[1-9][0-9]*")));
		// Customer and back-office login share the budget...
		login("/api/v1/auth/backoffice/login", "x@company.com", PASSWORD).andExpect(status().isTooManyRequests());
		// ...other endpoints have their own.
		register("john@example.com", PASSWORD).andExpect(status().isCreated());
		assertThat(countRows("login_attempts")).as("throttled requests do no work").isEqualTo(3);
	}

	@Test
	void oneInboxCannotBeFloodedWithResetEmails() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		for (int i = 0; i < 4; i++) {
			postJson("/api/v1/auth/password/forgot", Map.of("email", "john@example.com"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.message").value(
							"If an account exists for this email, a password reset link has been sent."));
		}
		assertThat(emails.sentTo("john@example.com", Kind.PASSWORD_RESET)).hasSize(2);
	}
}
