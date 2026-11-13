package com.miniGaj.com.property;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.common.outbox.OutboxDispatcher;
import com.miniGaj.com.iam.mail.EmailMessage;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/**
 * Phase 14: plot registration, KYC documents (identity numbers encrypted), media,
 * maker-checker verification with the land checklist.
 */
class PropertyIntegrationTest extends IamIntegrationTest {

	private static final byte[] PDF = "%PDF-1.7\ndocument".getBytes(StandardCharsets.US_ASCII);
	private static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1 };

	@Autowired private OutboxDispatcher outbox;

	private String john;
	private String admin;

	@BeforeEach
	void people() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		john = accessToken(customerLogin("john@example.com", PASSWORD));
		createBackOfficeUser("admin@company.com", "ADMIN", false);
		admin = accessToken(backOfficeLogin("admin@company.com", PASSWORD));
	}

	@Test
	void ownerRegistersSubmitsAndAReviewerVerifies() throws Exception {
		String created = createPlot(john).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.summary.status").value("DRAFT"))
				.andExpect(jsonPath("$.data.summary.plotCode").value(org.hamcrest.Matchers.matchesPattern("PLT-\\d{2}-\\d{6}")))
				.andExpect(jsonPath("$.data.summary.areaSqM").value(167.23)) // 200 gaj
				.andExpect(jsonPath("$.data.missingDocuments.length()").value(4))
				.andReturn().getResponse().getContentAsString();
		String plot = JsonPath.read(created, "$.data.summary.id");

		uploadAll(john, plot);
		authed(get("/api/v1/plots/{id}", plot), john)
				.andExpect(jsonPath("$.data.documents[?(@.type == 'IDENTITY_PROOF')].idNumberMasked").value("XXXX XXXX 9012"))
				.andExpect(jsonPath("$.data.missingDocuments.length()").value(0));
		// The number is stored encrypted, never in clear.
		assertThat(jdbc.queryForObject("select id_number_encrypted from mg_spe_test.plot_documents where type = 'IDENTITY_PROOF'",
				String.class)).startsWith("v1:").doesNotContain("9012");

		authed(post("/api/v1/plots/{id}/submit", plot), john).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.summary.status").value("KYC_SUBMITTED"));
		authed(get("/api/v1/plots/review-queue"), admin).andExpect(jsonPath("$.data.content[0].id").value(plot));

		// Not verifiable before documents and checks are done.
		authed(post("/api/v1/plots/{id}/approve", plot), admin).andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.details").isArray());

		acceptDocumentsAndPassChecks(admin, plot);
		authed(get("/api/v1/plots/{id}/documents/{doc}/id-number", plot, identityDocument(plot)), admin)
				.andExpect(jsonPath("$.data.number").value("234567789012"));
		authed(post("/api/v1/plots/{id}/approve", plot), admin).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.summary.status").value("VERIFIED"))
				.andExpect(jsonPath("$.data.history.length()").value(3));

		outbox.drain();
		assertThat(emails.sentTo("john@example.com", EmailMessage.Kind.NOTIFICATION))
				.anySatisfy(m -> assertThat(m.subject()).contains("is verified"));
		assertThat(countRows("audit_logs where action = 'ID_NUMBER_REVEALED'")).isEqualTo(1);
	}

	@Test
	void submissionNeedsTheRequiredDocuments() throws Exception {
		String plot = plotId(createPlot(john));
		upload(john, plot, "SALE_DEED", PDF).andExpect(status().isCreated());
		authed(post("/api/v1/plots/{id}/submit", plot), john)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.details.missingDocuments.length()").value(3));
	}

	@Test
	void filesAreCheckedAndIdentityNumbersValidated() throws Exception {
		String plot = plotId(createPlot(john));
		byte[] notAPdf = { 'M', 'Z', 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0 };
		upload(john, plot, "SALE_DEED", notAPdf).andExpect(status().isUnsupportedMediaType());
		authedMultipart(multipart("/api/v1/plots/{id}/documents", plot).file(file(PDF)).param("type", "IDENTITY_PROOF")
				.param("idDocumentKind", "AADHAAR").param("idNumber", "1234"), john)
				.andExpect(status().isBadRequest());
	}

	@Test
	void plotsArePrivateToOwnerAgentAndReviewers() throws Exception {
		String plot = plotId(createPlot(john));
		String docId = String.valueOf(((Number) JsonPath.read(upload(john, plot, "SALE_DEED", PDF)
				.andReturn().getResponse().getContentAsString(), "$.data.id")).longValue());
		registerVerified("mary@example.com", PASSWORD);
		String mary = accessToken(customerLogin("mary@example.com", PASSWORD));

		authed(get("/api/v1/plots/{id}", plot), mary).andExpect(status().isForbidden());
		authed(get("/api/v1/plots/{id}/documents/{doc}/file", plot, docId), mary).andExpect(status().isForbidden());
		authed(get("/api/v1/plots"), mary).andExpect(jsonPath("$.data.content.length()").value(0));

		authed(get("/api/v1/plots/{id}/documents/{doc}/file", plot, docId), john)
				.andExpect(status().isOk())
				.andExpect(header().string("Content-Type", "application/pdf"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(content().bytes(PDF));
	}

	@Test
	void agentsManagePlotsTheyRegisterButNobodyVerifiesTheirOwn() throws Exception {
		Long johnId = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow().getId();
		createBackOfficeUser("agent@company.com", "SALES_AGENT", false);
		createBackOfficeUser("agent2@company.com", "SALES_AGENT", false);
		String agent = accessToken(backOfficeLogin("agent@company.com", PASSWORD));
		String agent2 = accessToken(backOfficeLogin("agent2@company.com", PASSWORD));

		String plot = plotId(authed(post("/api/v1/plots/on-behalf/{owner}", johnId).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(plotBody())), agent)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.summary.onboardType").value("ASSISTED")));
		authed(get("/api/v1/plots"), agent).andExpect(jsonPath("$.data.content.length()").value(1));
		authed(get("/api/v1/plots"), agent2).andExpect(jsonPath("$.data.content.length()").value(0));
		authed(get("/api/v1/plots"), john).andExpect(jsonPath("$.data.content.length()").value(1));
		uploadMedia(agent, plot).andExpect(status().isCreated()).andExpect(jsonPath("$.data.cover").value(true));

		// An admin who registers a plot cannot verify it (maker-checker).
		String adminPlot = plotId(authed(post("/api/v1/plots/on-behalf/{owner}", johnId).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(plotBody())), admin));
		uploadAll(admin, adminPlot);
		authed(post("/api/v1/plots/{id}/submit", adminPlot), admin).andExpect(status().isOk());
		authed(put("/api/v1/plots/{id}/checks/SITE_VISITED", adminPlot).contentType(MediaType.APPLICATION_JSON)
				.content("{\"result\":\"PASS\"}"), admin)
				.andExpect(status().isForbidden());
		// Customers cannot register for somebody else.
		authed(post("/api/v1/plots/on-behalf/{owner}", johnId).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(plotBody())), john).andExpect(status().isForbidden());
	}

	@Test
	void rejectedPlotsAreFixedAndResubmitted() throws Exception {
		String plot = plotId(createPlot(john));
		uploadAll(john, plot);
		authed(post("/api/v1/plots/{id}/submit", plot), john).andExpect(status().isOk());
		authed(post("/api/v1/plots/{id}/reject", plot).contentType(MediaType.APPLICATION_JSON)
				.content("{\"reason\":\"Sale deed unreadable\"}"), admin)
				.andExpect(jsonPath("$.data.summary.status").value("REJECTED"))
				.andExpect(jsonPath("$.data.rejectionReason").value("Sale deed unreadable"));

		upload(john, plot, "SALE_DEED", PDF).andExpect(status().isCreated());
		authed(post("/api/v1/plots/{id}/submit", plot), john).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.summary.status").value("KYC_SUBMITTED"));
	}

	@Test
	void verifiedLandDetailsAreFrozen() throws Exception {
		String plot = plotId(createPlot(john));
		uploadAll(john, plot);
		authed(post("/api/v1/plots/{id}/submit", plot), john);
		acceptDocumentsAndPassChecks(admin, plot);
		authed(post("/api/v1/plots/{id}/approve", plot), admin).andExpect(status().isOk());

		Map<String, Object> body = plotBody();
		body.put("title", "Corner plot near highway");
		authed(put("/api/v1/plots/{id}", plot).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body)), john)
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.summary.title").value("Corner plot near highway"));
		body.put("area", 500);
		authed(put("/api/v1/plots/{id}", plot).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body)), john).andExpect(status().isConflict());
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	static Map<String, Object> plotBody() {
		Map<String, Object> body = new HashMap<>();
		body.put("title", "Residential plot, Sanganer");
		body.put("plotType", "RESIDENTIAL");
		body.put("area", 200);
		body.put("areaUnit", "GAJ");
		body.put("village", "Sanganer");
		body.put("district", "Jaipur");
		body.put("state", "Rajasthan");
		body.put("khasraNumber", "1234/5");
		body.put("latitude", 26.8205);
		body.put("longitude", 75.8019);
		body.put("askingPrice", 3600000);
		return body;
	}

	private ResultActions createPlot(String token) throws Exception {
		return authed(post("/api/v1/plots").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(plotBody())), token);
	}

	private void uploadAll(String token, String plot) throws Exception {
		for (String type : List.of("SALE_DEED", "REGISTRY", "ADDRESS_PROOF")) {
			upload(token, plot, type, PDF).andExpect(status().isCreated());
		}
		authedMultipart(multipart("/api/v1/plots/{id}/documents", plot).file(file(PDF)).param("type", "IDENTITY_PROOF")
				.param("idDocumentKind", "AADHAAR").param("idNumber", "2345 6778 9012"), token)
				.andExpect(status().isCreated());
	}

	private void acceptDocumentsAndPassChecks(String reviewer, String plot) throws Exception {
		String detail = authed(get("/api/v1/plots/{id}", plot), reviewer).andReturn().getResponse().getContentAsString();
		List<Number> ids = JsonPath.read(detail, "$.data.documents[*].id");
		for (Number id : ids) {
			authed(put("/api/v1/plots/{id}/documents/{doc}/review", plot, id.longValue()).contentType(MediaType.APPLICATION_JSON)
					.content("{\"status\":\"ACCEPTED\"}"), reviewer).andExpect(status().isOk());
		}
		for (VerificationCheck check : VerificationCheck.mandatoryChecks()) {
			authed(put("/api/v1/plots/{id}/checks/{check}", plot, check).contentType(MediaType.APPLICATION_JSON)
					.content("{\"result\":\"PASS\"}"), reviewer).andExpect(status().isOk());
		}
	}

	private long identityDocument(String plot) throws Exception {
		return jdbc.queryForObject("select d.id from mg_spe_test.plot_documents d join mg_spe_test.plots p on p.id = d.plot_id"
				+ " where d.type = 'IDENTITY_PROOF' and p.uuid = ?::uuid", Long.class, plot);
	}

	ResultActions upload(String token, String plot, String type, byte[] bytes) throws Exception {
		return authedMultipart(multipart("/api/v1/plots/{id}/documents", plot).file(file(bytes)).param("type", type), token);
	}

	ResultActions uploadMedia(String token, String plot) throws Exception {
		return authedMultipart(multipart("/api/v1/plots/{id}/media", plot)
				.file(new MockMultipartFile("file", "front.jpg", "image/jpeg", JPEG)).param("category", "front"), token);
	}

	private static MockMultipartFile file(byte[] bytes) {
		return new MockMultipartFile("file", "document.pdf", "application/pdf", bytes);
	}

	private ResultActions authedMultipart(MockMultipartHttpServletRequestBuilder request, String token) throws Exception {
		return mvc.perform(request.header("Authorization", "Bearer " + token));
	}

	private static String plotId(ResultActions created) throws Exception {
		return JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.data.summary.id");
	}
}
