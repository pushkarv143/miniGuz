package com.miniGaj.com.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.miniGaj.com.common.idempotency.IdempotencyService;
import com.miniGaj.com.common.outbox.OutboxDispatcher;
import com.miniGaj.com.common.outbox.OutboxHandler;
import com.miniGaj.com.common.outbox.OutboxService;
import com.miniGaj.com.files.FileKind;
import com.miniGaj.com.files.FileService;
import com.miniGaj.com.files.StoredFile;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.mail.EmailMessage;
import com.miniGaj.com.iam.support.IamIntegrationTest;
import com.miniGaj.com.notification.NotificationService;

/** Phase 13: request ids, ops endpoints, outbox, files, idempotency keys. */
@Import(PlatformIntegrationTest.FlakyHandlerConfig.class)
class PlatformIntegrationTest extends IamIntegrationTest {

	/** Fails on its first call, succeeds afterwards. */
	@TestConfiguration
	static class FlakyHandlerConfig {
		static final AtomicInteger CALLS = new AtomicInteger();

		@Bean
		OutboxHandler flakyHandler() {
			return new OutboxHandler() {
				@Override
				public String eventType() {
					return "TEST_FLAKY";
				}

				@Override
				public void handle(Message message) {
					if (CALLS.incrementAndGet() == 1) {
						throw new IllegalStateException("temporary failure");
					}
				}
			};
		}
	}

	@Autowired private OutboxService outboxService;
	@Autowired private OutboxDispatcher dispatcher;
	@Autowired private NotificationService notifications;
	@Autowired private FileService fileService;
	@Autowired private IdempotencyService idempotency;
	@Autowired private PlatformTransactionManager transactionManager;

	// ------------------------------------------------------------------
	// Request ids and ops endpoints
	// ------------------------------------------------------------------

	@Test
	void everyResponseCarriesARequestId() throws Exception {
		String generated = mvc.perform(get("/actuator/health")).andExpect(status().isOk())
				.andExpect(header().exists("X-Request-Id"))
				.andReturn().getResponse().getHeader("X-Request-Id");
		assertThat(generated).hasSize(36);

		mvc.perform(get("/actuator/health").header("X-Request-Id", "gateway-abc-123"))
				.andExpect(header().string("X-Request-Id", "gateway-abc-123"));
		// Garbage (e.g. log injection) is replaced, not echoed.
		mvc.perform(get("/actuator/health").header("X-Request-Id", "bad\nid"))
				.andExpect(header().string("X-Request-Id", org.hamcrest.Matchers.not("bad\nid")));
	}

	@Test
	void healthAndMetricsAreAvailableWithoutBusinessEndpointsOpeningUp() throws Exception {
		mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
		mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
		mvc.perform(get("/api/v1/auth/me")); // record at least one request metric
		String metrics = mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		assertThat(metrics).contains("http_server_requests_seconds").contains("application=\"minigaj-core\"");
		mvc.perform(get("/actuator/env")).andExpect(status().is4xxClientError());
	}

	// ------------------------------------------------------------------
	// Outbox
	// ------------------------------------------------------------------

	@Test
	void notificationsAreDeliveredAfterCommitOnly() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		Long john = userRepository.findByEmailIgnoreCase("john@example.com").orElseThrow().getId();
		emails.clear();

		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		tx.executeWithoutResult(s -> notifications.notifyUser(john, "Booking confirmed", "Your plot is booked.", null,
				"BOOKING", 1));
		// A rolled-back business change never notifies anyone.
		tx.executeWithoutResult(s -> {
			notifications.notifyUser(john, "Ghost", "Should never arrive", null, "BOOKING", 2);
			s.setRollbackOnly();
		});
		assertThat(emails.sentTo("john@example.com", EmailMessage.Kind.NOTIFICATION)).isEmpty();

		assertThat(dispatcher.drain()).isEqualTo(1);
		assertThat(emails.sentTo("john@example.com", EmailMessage.Kind.NOTIFICATION)).singleElement()
				.satisfies(m -> assertThat(m.subject()).isEqualTo("Booking confirmed"));
		assertThat(countRows("outbox_events where status = 'DONE'")).isEqualTo(1);
	}

	@Test
	void failedEventsAreRetriedWithBackoff() {
		FlakyHandlerConfig.CALLS.set(0);
		new TransactionTemplate(transactionManager)
				.executeWithoutResult(s -> outboxService.publish("TEST_FLAKY", "TEST", 1, Map.of("a", 1)));

		assertThat(dispatcher.dispatchDue(10)).isZero();
		assertThat(jdbc.queryForMap("select status, attempts, next_attempt_at > now() as later, last_error"
				+ " from mg_spe_test.outbox_events"))
				.containsEntry("status", "PENDING").containsEntry("attempts", 1).containsEntry("later", true)
				.satisfies(row -> assertThat((String) row.get("last_error")).contains("temporary failure"));

		jdbc.update("update mg_spe_test.outbox_events set next_attempt_at = now()");
		assertThat(dispatcher.dispatchDue(10)).isEqualTo(1);
		assertThat(countRows("outbox_events where status = 'DONE' and attempts = 2")).isEqualTo(1);
	}

	@Test
	void eventsWithoutAHandlerAreParked() {
		new TransactionTemplate(transactionManager)
				.executeWithoutResult(s -> outboxService.publish("NOBODY_LISTENS", "TEST", 1, Map.of()));
		dispatcher.drain();
		assertThat(countRows("outbox_events where status = 'DEAD'")).isEqualTo(1);
	}

	// ------------------------------------------------------------------
	// Files
	// ------------------------------------------------------------------

	@Test
	void filesAreAcceptedByContentNotByName() throws Exception {
		byte[] pdf = "%PDF-1.7\nhello".getBytes(StandardCharsets.US_ASCII);
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		StoredFile stored = tx.execute(s -> fileService.store(new MockMultipartFile("f", "../../deed.pdf", "text/html", pdf),
				"KYC_DOCUMENT", null, Set.of(FileKind.PDF, FileKind.JPEG), 1024));
		assertThat(stored.getContentType()).isEqualTo("application/pdf");
		assertThat(stored.getOriginalName()).isEqualTo("deed.pdf");
		assertThat(stored.getSha256()).isEqualTo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf)));
		try (InputStream in = fileService.open(stored.getId()).content()) {
			assertThat(in.readAllBytes()).isEqualTo(pdf);
		}

		// An executable renamed to .pdf is still not a PDF.
		byte[] exe = { 'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0, 4, 0, 0, 0, (byte) 0xFF, (byte) 0xFF, 0, 0 };
		assertThatThrownBy(() -> tx.execute(s -> fileService.store(new MockMultipartFile("f", "deed.pdf",
				"application/pdf", exe), "KYC_DOCUMENT", null, Set.of(FileKind.PDF), 1024)))
				.isInstanceOf(ApiException.class).hasMessageContaining("Allowed file types: pdf");
		assertThatThrownBy(() -> tx.execute(s -> fileService.store(new MockMultipartFile("f", "big.pdf",
				"application/pdf", pdf), "KYC_DOCUMENT", null, Set.of(FileKind.PDF), 5)))
				.isInstanceOf(ApiException.class).hasMessageContaining("larger");
		assertThat(countRows("stored_files")).isEqualTo(1);
	}

	// ------------------------------------------------------------------
	// Idempotency keys
	// ------------------------------------------------------------------

	@Test
	void aRetriedRequestReturnsTheFirstResult() {
		AppUser user = createBackOfficeUser("finance@company.com", "FINANCE_MANAGER", false);
		AtomicInteger executions = new AtomicInteger();
		TransactionTemplate tx = new TransactionTemplate(transactionManager);

		String first = tx.execute(s -> idempotency.run(user.getId(), "pay-123", "POST /payments {100}", String.class,
				() -> "payment-" + executions.incrementAndGet()));
		String retry = tx.execute(s -> idempotency.run(user.getId(), "pay-123", "POST /payments {100}", String.class,
				() -> "payment-" + executions.incrementAndGet()));

		assertThat(first).isEqualTo("payment-1");
		assertThat(retry).isEqualTo("payment-1");
		assertThat(executions).hasValue(1);
		assertThatThrownBy(() -> tx.execute(s -> idempotency.run(user.getId(), "pay-123", "POST /payments {999}",
				String.class, () -> "other")))
				.isInstanceOf(ApiException.class).hasMessageContaining("different request");
	}
}
