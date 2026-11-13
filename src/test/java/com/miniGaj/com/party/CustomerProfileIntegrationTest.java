package com.miniGaj.com.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/**
 * Phase 11: the original UserDetails / UserProfile / Address fields as customer
 * profile, addresses and DPDP consents - own data only, from the token.
 */
class CustomerProfileIntegrationTest extends IamIntegrationTest {

	private String token;
	private Long johnId;

	@BeforeEach
	void signedInCustomer() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		token = accessToken(customerLogin("john@example.com", PASSWORD));
		johnId = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow().getId();
	}

	// ------------------------------------------------------------------
	// Profile
	// ------------------------------------------------------------------

	@Test
	void registrationCreatesTheProfileAndConsentRecords() throws Exception {
		authed(get("/api/v1/me/profile"), token)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.email").value("john@example.com"))
				.andExpect(jsonPath("$.data.signupChannel").value("WEB"))
				.andExpect(jsonPath("$.data.preferredLanguage").value("en"));

		authed(get("/api/v1/me/consents"), token)
				.andExpect(jsonPath("$.data[?(@.type == 'TERMS')].granted").value(true))
				.andExpect(jsonPath("$.data[?(@.type == 'TERMS')].upToDate").value(true))
				.andExpect(jsonPath("$.data[?(@.type == 'PRIVACY')].granted").value(true))
				.andExpect(jsonPath("$.data[?(@.type == 'MARKETING')].granted").value(false));
		assertThat(countRows("consents where ip_address is not null")).isEqualTo(2);
	}

	@Test
	void customerUpdatesTheirProfile() throws Exception {
		updateProfile(token, profile())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.dateOfBirth").value("1990-05-17"))
				.andExpect(jsonPath("$.data.gender").value("MALE"))
				.andExpect(jsonPath("$.data.whatsappNo").value("+919876543210"))
				.andExpect(jsonPath("$.data.intent").value("BUYER"))
				.andExpect(jsonPath("$.data.investmentCategories[0]").value("RESIDENTIAL"))
				.andExpect(jsonPath("$.data.preferredMarkets[0]").value("JAIPUR"));

		// The audit trail names the changed fields without copying personal data.
		String audit = jdbc.queryForObject("select new_value from mg_spe_test.audit_logs where action = 'PROFILE_UPDATED'",
				String.class);
		assertThat(audit).contains("dateOfBirth", "whatsappNo").doesNotContain("1990", "9876543210");
	}

	@Test
	void profileInputIsValidated() throws Exception {
		Map<String, Object> body = profile();
		body.put("budgetMin", 5000000);
		body.put("budgetMax", 100);
		updateProfile(token, body).andExpect(status().isBadRequest());

		body = profile();
		body.put("dateOfBirth", "2999-01-01");
		updateProfile(token, body).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.details[0].field").value("dateOfBirth"));

		body = profile();
		body.put("whatsappNo", "123");
		updateProfile(token, body).andExpect(status().isBadRequest());
	}

	// ------------------------------------------------------------------
	// Addresses
	// ------------------------------------------------------------------

	@Test
	void exactlyOneAddressIsPrimary() throws Exception {
		Long home = addressId(addAddress(token, address("HOME", null)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.primary").value(true)));
		Long office = addressId(addAddress(token, address("OFFICE", true)).andExpect(jsonPath("$.data.primary").value(true)));

		authed(get("/api/v1/me/addresses"), token)
				.andExpect(jsonPath("$.data.length()").value(2))
				.andExpect(jsonPath("$.data[0].id").value(office.intValue()))
				.andExpect(jsonPath("$.data[1].primary").value(false));

		authed(delete("/api/v1/me/addresses/{id}", office), token).andExpect(status().isOk());
		authed(get("/api/v1/me/addresses"), token)
				.andExpect(jsonPath("$.data[0].id").value(home.intValue()))
				.andExpect(jsonPath("$.data[0].primary").value(true));
	}

	@Test
	void addressesAreValidatedAndPrivate() throws Exception {
		Map<String, Object> bad = address("HOME", null);
		bad.put("postalCode", "12345");
		addAddress(token, bad).andExpect(status().isBadRequest());

		Long johns = addressId(addAddress(token, address("HOME", null)));
		registerVerified("mary@example.com", PASSWORD);
		String mary = accessToken(customerLogin("mary@example.com", PASSWORD));
		authed(put("/api/v1/me/addresses/{id}", johns).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(address("OTHER", null))), mary)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.error.code").value("ADDRESS_NOT_FOUND"));
		authed(delete("/api/v1/me/addresses/{id}", johns), mary).andExpect(status().isNotFound());
	}

	@Test
	void addressesUseRealIndianStatesAndPinCodes() throws Exception {
		// Any common spelling is stored as India Post spells it.
		Map<String, Object> casual = address("HOME", null);
		casual.put("state", "rajasthan");
		casual.put("district", "JAIPUR");
		addAddress(token, casual).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.state").value("Rajasthan"))
				.andExpect(jsonPath("$.data.district").value("Jaipur"));

		Map<String, Object> unknownPin = address("OFFICE", null);
		unknownPin.put("postalCode", "123456");
		addAddress(token, unknownPin).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.details[0].field").value("postalCode"))
				.andExpect(jsonPath("$.error.details[0].message").value("PIN code 123456 does not exist"));

		Map<String, Object> wrongState = address("OFFICE", null);
		wrongState.put("state", "Gujarat");
		addAddress(token, wrongState).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.details[0].message").value("PIN code 302001 is in Rajasthan, not Gujarat"));

		Map<String, Object> notAState = address("OFFICE", null);
		notAState.put("state", "Atlantis");
		addAddress(token, notAState).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.details[0].field").value("state"));

		// A district India Post does not list yet is kept as typed.
		Map<String, Object> newDistrict = address("OTHER", null);
		newDistrict.put("district", "Jaipur Gramin");
		addAddress(token, newDistrict).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.district").value("Jaipur Gramin"));
	}

	@Test
	void pinCodesStatesAndDistrictsAreLookedUpWithoutSigningIn() throws Exception {
		mvc.perform(get("/api/v1/geo/pincodes/303301")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.state").value("Rajasthan"))
				.andExpect(jsonPath("$.data.district").value("Jaipur"))
				.andExpect(jsonPath("$.data.offices[0].officeType").value("PO"));
		mvc.perform(get("/api/v1/geo/pincodes/123456")).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/geo/states")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(36));
		mvc.perform(get("/api/v1/geo/districts").param("state", "Orissa")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.hasItem("Cuttack")));
	}

	// ------------------------------------------------------------------
	// Consents
	// ------------------------------------------------------------------

	@Test
	void marketingCanBeWithdrawnButTermsCannot() throws Exception {
		consent(token, "MARKETING", true).andExpect(status().isOk());
		consent(token, "MARKETING", false).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[?(@.type == 'MARKETING')].granted").value(false));
		consent(token, "TERMS", false).andExpect(status().isConflict());
		// Full history is kept.
		assertThat(countRows("consents where type = 'MARKETING'")).isEqualTo(2);
	}

	// ------------------------------------------------------------------
	// Back office
	// ------------------------------------------------------------------

	@Test
	void supportStaffSeeCustomersAgentsOnlyTheirOwn() throws Exception {
		addAddress(token, address("HOME", null));
		createBackOfficeUser("support@company.com", "CUSTOMER_SUPPORT", false);
		createBackOfficeUser("agent@company.com", "SALES_AGENT", false);

		authed(get("/api/v1/admin/customers/{id}", johnId), accessToken(backOfficeLogin("support@company.com", PASSWORD)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profile.email").value("john@example.com"))
				.andExpect(jsonPath("$.data.addresses.length()").value(1))
				.andExpect(jsonPath("$.data.consents.length()").value(3));

		// OWN scope reaches customers the agent onboarded; John signed up himself.
		authed(get("/api/v1/admin/customers/{id}", johnId), accessToken(backOfficeLogin("agent@company.com", PASSWORD)))
				.andExpect(status().isForbidden());
		// Customers never reach admin APIs.
		authed(get("/api/v1/admin/customers/{id}", johnId), token).andExpect(status().isForbidden());
	}

	@Test
	void profileApisNeedASignedInUser() throws Exception {
		mvc.perform(get("/api/v1/me/profile")).andExpect(status().isUnauthorized());
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private static Map<String, Object> profile() {
		Map<String, Object> body = new HashMap<>();
		body.put("dateOfBirth", "1990-05-17");
		body.put("gender", "MALE");
		body.put("maritalStatus", "MARRIED");
		body.put("occupation", "Teacher");
		body.put("whatsappNo", "98765 43210");
		body.put("preferredLanguage", "hi");
		body.put("intent", "BUYER");
		body.put("budgetMin", 1500000);
		body.put("budgetMax", 4000000);
		body.put("investmentCategories", List.of("RESIDENTIAL", "AGRICULTURAL"));
		body.put("preferredMarkets", List.of("jaipur", "Dubai"));
		return body;
	}

	private static Map<String, Object> address(String type, Boolean primary) {
		Map<String, Object> body = new HashMap<>();
		body.put("type", type);
		body.put("line1", "12 MI Road");
		body.put("city", "Jaipur");
		body.put("district", "Jaipur");
		body.put("state", "Rajasthan");
		body.put("postalCode", "302001");
		body.put("latitude", 26.9124);
		body.put("longitude", 75.7873);
		if (primary != null) {
			body.put("primary", primary);
		}
		return body;
	}

	private ResultActions updateProfile(String accessToken, Map<String, Object> body) throws Exception {
		return authed(put("/api/v1/me/profile").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body)), accessToken);
	}

	private ResultActions addAddress(String accessToken, Map<String, Object> body) throws Exception {
		return authed(post("/api/v1/me/addresses").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body)), accessToken);
	}

	private ResultActions consent(String accessToken, String type, boolean granted) throws Exception {
		return authed(post("/api/v1/me/consents").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("type", type, "granted", granted))), accessToken);
	}

	private static Long addressId(ResultActions result) throws Exception {
		Number id = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id");
		return id.longValue();
	}
}
