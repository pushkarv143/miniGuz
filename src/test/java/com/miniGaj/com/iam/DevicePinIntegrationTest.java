package com.miniGaj.com.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/** Phase 11: the app's quick-login PIN (old M-PIN), bound to one trusted device. */
class DevicePinIntegrationTest extends IamIntegrationTest {

	private static final String PHONE = "9876543210";
	private static final String E164 = "+919876543210";

	private String token;

	@BeforeEach
	void signedInCustomer() throws Exception {
		token = accessToken(phoneSignup(PHONE, E164, "Ravi"));
	}

	@Test
	void trustedDeviceSignsInWithItsPin() throws Exception {
		String registered = registerDevice(token, "482916").andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.deviceSecret").exists())
				.andReturn().getResponse().getContentAsString();
		String deviceId = JsonPath.read(registered, "$.data.deviceId");
		String secret = JsonPath.read(registered, "$.data.deviceSecret");
		// Neither the secret nor the PIN is stored in clear.
		assertThat(jdbc.queryForObject("select secret_hash || pin_hash from mg_spe_test.trusted_devices", String.class))
				.doesNotContain(secret).doesNotContain("482916");

		String login = pinLogin(deviceId, secret, "482916").andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		authed(get("/api/v1/auth/me"), accessToken(login)).andExpect(jsonPath("$.data.phone").value(E164));
		assertThat(countRows("user_sessions where login_method = 'DEVICE_PIN'")).isEqualTo(1);

		authed(get("/api/v1/auth/devices"), token)
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].lastUsedAt").exists());
	}

	@Test
	void guessablePinsAreRefused() throws Exception {
		for (String pin : new String[] { "1111", "1234", "987654", "12a4", "123" }) {
			registerDevice(token, pin).andExpect(status().is4xxClientError());
		}
		registerDevice(token, "1234").andExpect(jsonPath("$.error.code").value("WEAK_PIN"));
		assertThat(countRows("trusted_devices")).isZero();
	}

	@Test
	void wrongPinsRevokeTheDevice() throws Exception {
		String registered = registerDevice(token, "482916").andReturn().getResponse().getContentAsString();
		String deviceId = JsonPath.read(registered, "$.data.deviceId");
		String secret = JsonPath.read(registered, "$.data.deviceSecret");

		for (int i = 0; i < 4; i++) {
			pinLogin(deviceId, secret, "000000").andExpect(status().isUnauthorized());
		}
		pinLogin(deviceId, secret, "000000").andExpect(status().isUnauthorized());
		// Revoked: the right PIN no longer works, a full phone login is needed.
		pinLogin(deviceId, secret, "482916").andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
		assertThat(countRows("trusted_devices where revoke_reason = 'TOO_MANY_WRONG_PINS'")).isEqualTo(1);
	}

	@Test
	void thePinIsUselessWithoutTheDeviceSecret() throws Exception {
		String registered = registerDevice(token, "482916").andReturn().getResponse().getContentAsString();
		String deviceId = JsonPath.read(registered, "$.data.deviceId");

		pinLogin(deviceId, "not-the-secret", "482916").andExpect(status().isUnauthorized());
		assertThat(countRows("user_sessions where login_method = 'DEVICE_PIN'")).isZero();
	}

	@Test
	void logoutEverywhereAndRemovingADeviceStopItsPin() throws Exception {
		String first = registerDevice(token, "482916").andReturn().getResponse().getContentAsString();
		String second = registerDevice(token, "592817").andReturn().getResponse().getContentAsString();

		authed(delete("/api/v1/auth/devices/{id}", (String) JsonPath.read(first, "$.data.deviceId")), token)
				.andExpect(status().isOk());
		pinLogin(JsonPath.read(first, "$.data.deviceId"), JsonPath.read(first, "$.data.deviceSecret"), "482916")
				.andExpect(status().isUnauthorized());

		authed(post("/api/v1/auth/logout-all"), token).andExpect(status().isOk());
		pinLogin(JsonPath.read(second, "$.data.deviceId"), JsonPath.read(second, "$.data.deviceSecret"), "592817")
				.andExpect(status().isUnauthorized());
	}

	@Test
	void devicesOfOtherUsersCannotBeTouched() throws Exception {
		String registered = registerDevice(token, "482916").andReturn().getResponse().getContentAsString();
		String other = accessToken(phoneSignup("9123456789", "+919123456789", "Mary"));

		authed(delete("/api/v1/auth/devices/{id}", (String) JsonPath.read(registered, "$.data.deviceId")), other)
				.andExpect(status().isNotFound());
	}

	@Test
	void registeringADeviceNeedsARecentSignIn() throws Exception {
		jdbc.update("update mg_spe_test.user_sessions set created_at = now() - interval '1 hour'");
		registerDevice(token, "482916")
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("REAUTHENTICATION_REQUIRED"));
	}

	@Test
	void employeesCannotUseDevicePins() throws Exception {
		createBackOfficeUser("agent@company.com", "SALES_AGENT", false);
		String employee = accessToken(backOfficeLogin("agent@company.com", PASSWORD));
		registerDevice(employee, "482916").andExpect(status().isForbidden());
	}

	private ResultActions registerDevice(String accessToken, String pin) throws Exception {
		return authed(post("/api/v1/auth/devices").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("deviceName", "Pixel 8", "pin", pin))), accessToken);
	}

	private ResultActions pinLogin(String deviceId, String secret, String pin) throws Exception {
		return postJson("/api/v1/auth/pin-login", Map.of("deviceId", deviceId, "deviceSecret", secret, "pin", pin));
	}
}
