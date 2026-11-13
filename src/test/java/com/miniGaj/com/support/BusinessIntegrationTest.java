package com.miniGaj.com.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.iam.support.IamIntegrationTest;
import com.miniGaj.com.property.VerificationCheck;

/** Fixtures for the business modules: verified plots, published listings. */
public abstract class BusinessIntegrationTest extends IamIntegrationTest {

	protected static final byte[] PDF = "%PDF-1.7\ndocument".getBytes(StandardCharsets.US_ASCII);
	protected static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1 };

	protected static Map<String, Object> plotBody(String village, double lat, double lng) {
		Map<String, Object> body = new HashMap<>();
		body.put("title", "Residential plot, " + village);
		body.put("description", "200 gaj plot near the main road in " + village);
		body.put("plotType", "RESIDENTIAL");
		body.put("area", 200);
		body.put("areaUnit", "GAJ");
		body.put("village", village);
		body.put("district", "Jaipur");
		body.put("state", "Rajasthan");
		body.put("khasraNumber", "1234/5");
		body.put("latitude", lat);
		body.put("longitude", lng);
		body.put("askingPrice", 3600000);
		return body;
	}

	/** Registers a plot for the owner token (or on behalf when {@code ownerUserId} is set), gets it verified. */
	protected String verifiedPlot(String registrarToken, Long ownerUserId, String reviewerToken, String village)
			throws Exception {
		String plot = submittedPlot(registrarToken, ownerUserId, village);
		verify(plot, reviewerToken);
		return plot;
	}

	/** Registers a plot with its documents and a photo, and submits it (KYC_SUBMITTED). */
	protected String submittedPlot(String registrarToken, Long ownerUserId, String village) throws Exception {
		String path = ownerUserId == null ? "/api/v1/plots" : "/api/v1/plots/on-behalf/" + ownerUserId;
		String created = authed(post(path).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(plotBody(village, 26.8205, 75.8019))), registrarToken)
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String plot = JsonPath.read(created, "$.data.summary.id");
		for (String type : List.of("SALE_DEED", "REGISTRY", "ADDRESS_PROOF")) {
			multipartAuthed(multipart("/api/v1/plots/{id}/documents", plot)
					.file(new MockMultipartFile("file", "d.pdf", "application/pdf", PDF)).param("type", type), registrarToken)
					.andExpect(status().isCreated());
		}
		multipartAuthed(multipart("/api/v1/plots/{id}/documents", plot)
				.file(new MockMultipartFile("file", "id.pdf", "application/pdf", PDF)).param("type", "IDENTITY_PROOF")
				.param("idDocumentKind", "PAN").param("idNumber", "ABCDE1234F"), registrarToken)
				.andExpect(status().isCreated());
		multipartAuthed(multipart("/api/v1/plots/{id}/media", plot)
				.file(new MockMultipartFile("file", "front.jpg", "image/jpeg", JPEG)), registrarToken)
				.andExpect(status().isCreated());
		authed(post("/api/v1/plots/{id}/submit", plot), registrarToken).andExpect(status().isOk());
		return plot;
	}

	/** A reviewer accepts every document, passes every mandatory check and approves (VERIFIED). */
	protected void verify(String plot, String reviewerToken) throws Exception {
		String detail = authed(get("/api/v1/plots/{id}", plot), reviewerToken).andReturn().getResponse().getContentAsString();
		List<Number> ids = JsonPath.read(detail, "$.data.documents[*].id");
		for (Number id : ids) {
			authed(put("/api/v1/plots/{id}/documents/{doc}/review", plot, id.longValue())
					.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACCEPTED\"}"), reviewerToken)
					.andExpect(status().isOk());
		}
		for (VerificationCheck check : VerificationCheck.mandatoryChecks()) {
			authed(put("/api/v1/plots/{id}/checks/{check}", plot, check).contentType(MediaType.APPLICATION_JSON)
					.content("{\"result\":\"PASS\"}"), reviewerToken).andExpect(status().isOk());
		}
		authed(post("/api/v1/plots/{id}/approve", plot), reviewerToken).andExpect(status().isOk());
	}

	/** Creates and publishes a listing; SHARED with the given unit prices, WHOLE when one price. */
	protected String publishedListing(String staffToken, String plot, long... unitPrices) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("plotId", plot);
		body.put("title", "Plots in Sanganer, Jaipur");
		if (unitPrices.length == 1) {
			body.put("saleMode", "WHOLE");
			body.put("price", unitPrices[0]);
		} else {
			body.put("saleMode", "SHARED");
			List<Map<String, Object>> units = new java.util.ArrayList<>();
			for (long price : unitPrices) {
				units.add(Map.of("areaSqM", 50, "price", price));
			}
			body.put("units", units);
		}
		String created = authed(post("/api/v1/listings").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body)), staffToken)
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String listing = JsonPath.read(created, "$.data.listing.id");
		authed(post("/api/v1/listings/{id}/publish", listing), staffToken).andExpect(status().isOk());
		return listing;
	}

	protected long unitId(String listing, int index) throws Exception {
		Number id = JsonPath.read(mvc.perform(get("/api/v1/listings/{id}", listing)).andReturn().getResponse()
				.getContentAsString(), "$.data.units[" + index + "].id");
		return id.longValue();
	}

	protected Long userIdOf(String email) {
		return userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
	}

	protected ResultActions multipartAuthed(MockMultipartHttpServletRequestBuilder request, String token) throws Exception {
		return mvc.perform(request.header("Authorization", "Bearer " + token));
	}

	protected ResultActions putJson(String token, String path, Object body, Object... vars) throws Exception {
		return authed(put(path, vars).contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(body)),
				token);
	}

	protected ResultActions postJsonAuthed(String token, String path, Object body, Object... vars) throws Exception {
		return authed(post(path, vars).contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(body)),
				token);
	}
}
