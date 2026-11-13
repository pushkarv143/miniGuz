package com.miniGaj.com.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.mail.EmailMessage;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/**
 * Phase 11: the original app's mobile OTP sign-up / login, rebuilt on IAM -
 * hashed, expiring, attempt-limited codes and no account enumeration.
 */
class PhoneAuthIntegrationTest extends IamIntegrationTest {

	private static final String RAVI = "98765 43210";
	private static final String RAVI_E164 = "+919876543210";

	@Test
	void newNumberSignsUpWithOtpAndIsSignedIn() throws Exception {
		String challengeId = sendOtp(RAVI);
		assertThat(sms.sent()).hasSize(1);
		assertThat(sms.sent().get(0).to()).isEqualTo(RAVI_E164);
		// The code is stored only as an HMAC.
		assertThat(jdbc.queryForObject("select code_hash from mg_spe_test.otp_challenges", String.class))
				.hasSize(64).doesNotContain(sms.lastCode(RAVI_E164));

		verifyOtp(challengeId, wrong(sms.lastCode(RAVI_E164)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("OTP_INVALID"))
				.andExpect(jsonPath("$.error.details.remainingAttempts").value(4));

		String verified = verifyOtp(challengeId, sms.lastCode(RAVI_E164))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("SIGNUP_REQUIRED"))
				.andExpect(jsonPath("$.data.tokens").doesNotExist())
				.andExpect(jsonPath("$.data.maskedPhone").value("+91******3210"))
				.andReturn().getResponse().getContentAsString();
		String signupToken = JsonPath.read(verified, "$.data.signupToken");

		Map<String, Object> body = new HashMap<>();
		body.put("signupToken", signupToken);
		body.put("firstName", "Ravi");
		body.put("acceptTerms", true);
		body.put("marketingOptIn", true);
		body.put("channel", "APP");
		String registered = postJson("/api/v1/auth/otp/register", body)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.accessToken").exists())
				.andReturn().getResponse().getContentAsString();

		AppUser ravi = userRepository.findByPhoneAndPhoneVerifiedAtIsNotNullAndDeletedAtIsNull(RAVI_E164).orElseThrow();
		assertThat(ravi.getEmail()).isNull();
		assertThat(ravi.getPasswordHash()).isNull();
		assertThat(jdbc.queryForObject("select signup_channel from mg_spe_test.customer_profiles where user_id = ?",
				String.class, ravi.getId())).isEqualTo("APP");
		assertThat(countRows("consents where granted and type in ('TERMS', 'PRIVACY', 'MARKETING')")).isEqualTo(3);
		assertThat(countRows("user_sessions where login_method = 'OTP'")).isEqualTo(1);

		authed(get("/api/v1/auth/me"), accessToken(registered))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.phone").value(RAVI_E164))
				.andExpect(jsonPath("$.data.phoneVerified").value(true))
				.andExpect(jsonPath("$.data.roles[0]").value("CUSTOMER"));

		// The sign-up token is single use.
		postJson("/api/v1/auth/otp/register", body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("SIGNUP_TOKEN_INVALID"));
	}

	@Test
	void existingCustomerSignsInWithOtpWhateverFormatTheyType() throws Exception {
		phoneSignup(RAVI, RAVI_E164, "Ravi");
		Long raviId = userRepository.findByPhoneAndPhoneVerifiedAtIsNotNullAndDeletedAtIsNull(RAVI_E164).orElseThrow().getId();

		String challengeId = sendOtp("+91-98765-43210");
		String body = verifyOtp(challengeId, sms.lastCode(RAVI_E164))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("LOGGED_IN"))
				.andExpect(jsonPath("$.data.signupToken").doesNotExist())
				.andReturn().getResponse().getContentAsString();

		authed(get("/api/v1/auth/me"), JsonPath.read(body, "$.data.tokens.accessToken"))
				.andExpect(jsonPath("$.data.id").value(raviId.intValue()));
		assertThat(countRows("users")).isEqualTo(1);
	}

	@Test
	void aCodeCannotBeGuessedForever() throws Exception {
		String challengeId = sendOtp(RAVI);
		String code = sms.lastCode(RAVI_E164);
		for (int i = 0; i < 4; i++) {
			verifyOtp(challengeId, wrong(code)).andExpect(jsonPath("$.error.code").value("OTP_INVALID"));
		}
		verifyOtp(challengeId, wrong(code)).andExpect(jsonPath("$.error.code").value("OTP_EXPIRED"));
		// Even the right code is now useless.
		verifyOtp(challengeId, code).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("OTP_EXPIRED"));
	}

	@Test
	void aNewCodeReplacesTheOldOne() throws Exception {
		String first = sendOtp(RAVI);
		String firstCode = sms.lastCode(RAVI_E164);
		sendOtp(RAVI);

		verifyOtp(first, firstCode).andExpect(jsonPath("$.error.code").value("OTP_EXPIRED"));
	}

	@Test
	void invalidNumbersAreRejected() throws Exception {
		postJson("/api/v1/auth/otp/send", Map.of("phone", "12345"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
		assertThat(sms.sent()).isEmpty();
	}

	@Test
	void employeesCannotSignInWithOtp() throws Exception {
		AppUser employee = createBackOfficeUser("agent@company.com", "SALES_AGENT", false);
		employee.setPhone(RAVI_E164);
		employee.setPhoneVerifiedAt(Instant.now());
		userRepository.save(employee);

		String challengeId = sendOtp(RAVI);
		verifyOtp(challengeId, sms.lastCode(RAVI_E164))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
		assertThat(countRows("user_sessions")).isZero();
	}

	@Test
	void emailCustomerVerifiesAPhoneAndCanThenUseOtp() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		String token = accessToken(customerLogin("john@example.com", PASSWORD));
		Long johnId = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow().getId();

		String sent = authed(post("/api/v1/auth/phone/send").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("phone", RAVI))), token)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		authed(post("/api/v1/auth/phone/verify").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("challengeId", JsonPath.read(sent, "$.data.challengeId"),
						"code", sms.lastCode(RAVI_E164)))), token)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.phoneVerified").value(true));

		authed(get("/api/v1/auth/me"), otpLogin(RAVI, RAVI_E164)).andExpect(jsonPath("$.data.id").value(johnId.intValue()));

		// A verified phone only changes through verification.
		authed(put("/api/v1/auth/me").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("firstName", "John", "phone", "9123456789"))), token)
				.andExpect(status().isConflict());
	}

	@Test
	void aPhoneProvenByOneAccountCannotBeClaimedByAnother() throws Exception {
		phoneSignup(RAVI, RAVI_E164, "Ravi");
		registerVerified("john@example.com", PASSWORD);
		String john = accessToken(customerLogin("john@example.com", PASSWORD));

		String sent = authed(post("/api/v1/auth/phone/send").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("phone", RAVI))), john)
				.andReturn().getResponse().getContentAsString();
		authed(post("/api/v1/auth/phone/verify").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("challengeId", JsonPath.read(sent, "$.data.challengeId"),
						"code", sms.lastCode(RAVI_E164)))), john)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.code").value("PHONE_IN_USE"));
	}

	@Test
	void aChallengeOfOneUserCannotBeUsedByAnother() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		registerVerified("mary@example.com", PASSWORD);
		String john = accessToken(customerLogin("john@example.com", PASSWORD));
		String mary = accessToken(customerLogin("mary@example.com", PASSWORD));

		String sent = authed(post("/api/v1/auth/phone/send").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("phone", RAVI))), john)
				.andReturn().getResponse().getContentAsString();
		authed(post("/api/v1/auth/phone/verify").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("challengeId", JsonPath.read(sent, "$.data.challengeId"),
						"code", sms.lastCode(RAVI_E164)))), mary)
				.andExpect(jsonPath("$.error.code").value("OTP_EXPIRED"));
	}

	@Test
	void phoneSignupWithEmailSendsAVerificationLink() throws Exception {
		String challengeId = sendOtp(RAVI);
		String verified = verifyOtp(challengeId, sms.lastCode(RAVI_E164)).andReturn().getResponse().getContentAsString();
		Map<String, Object> body = new HashMap<>();
		body.put("signupToken", JsonPath.read(verified, "$.data.signupToken"));
		body.put("firstName", "Ravi");
		body.put("email", "Ravi@Example.com");
		body.put("password", PASSWORD);
		body.put("acceptTerms", true);
		postJson("/api/v1/auth/otp/register", body).andExpect(status().isCreated());

		AppUser ravi = userRepository.findByEmailIgnoreCase("ravi@example.com").orElseThrow();
		assertThat(ravi.isPhoneVerified()).isTrue();
		assertThat(ravi.isEmailVerified()).isFalse();
		assertThat(emails.sentTo("ravi@example.com", EmailMessage.Kind.EMAIL_VERIFICATION)).hasSize(1);
	}

	@Test
	void termsMustBeAccepted() throws Exception {
		Map<String, Object> body = registration("john@example.com", PASSWORD);
		body.put("acceptTerms", false);
		postJson("/api/v1/auth/customer/register", body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
		assertThat(countRows("users")).isZero();
	}

	private static String wrong(String code) {
		char last = code.charAt(code.length() - 1);
		return code.substring(0, code.length() - 1) + (last == '9' ? '0' : (char) (last + 1));
	}
}
