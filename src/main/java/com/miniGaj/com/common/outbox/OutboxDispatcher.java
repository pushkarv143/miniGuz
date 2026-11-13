package com.miniGaj.com.common.outbox;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Delivers outbox events to their {@link OutboxHandler}. Safe with many instances:
 * each batch is claimed with {@code FOR UPDATE SKIP LOCKED}, so two nodes never
 * handle the same event at once. Failures are retried with exponential backoff and
 * parked as DEAD after {@code outbox.max-attempts}.
 */
@Slf4j
@Component
public class OutboxDispatcher {

	private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
	};

	private final OutboxEventRepository repository;
	private final Map<String, OutboxHandler> handlers;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate claimTx;
	private final TransactionTemplate handlerTx;
	private final JsonMapper jsonMapper;
	private final Clock clock;
	private final String table;
	private final boolean enabled;
	private final int maxAttempts;

	public OutboxDispatcher(OutboxEventRepository repository, List<OutboxHandler> handlers, JdbcTemplate jdbc,
			PlatformTransactionManager transactionManager, JsonMapper jsonMapper, Clock clock,
			@Value("${spring.jpa.properties.hibernate.default_schema:}") String schema,
			@Value("${outbox.dispatcher.enabled:true}") boolean enabled,
			@Value("${outbox.max-attempts:10}") int maxAttempts) {
		this.repository = repository;
		this.handlers = handlers.stream().collect(Collectors.toMap(OutboxHandler::eventType, Function.identity()));
		this.jdbc = jdbc;
		this.claimTx = new TransactionTemplate(transactionManager);
		this.handlerTx = new TransactionTemplate(transactionManager);
		this.handlerTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.jsonMapper = jsonMapper;
		this.clock = clock;
		this.table = (schema == null || schema.isBlank() ? "" : schema.trim() + ".") + "outbox_events";
		this.enabled = enabled;
		this.maxAttempts = maxAttempts;
	}

	@Scheduled(fixedDelayString = "${outbox.poll-interval:2s}")
	public void poll() {
		if (enabled) {
			dispatchDue(100);
		}
	}

	/**
	 * Handles up to {@code batchSize} due events.
	 *
	 * @return how many were handled successfully
	 */
	public int dispatchDue(int batchSize) {
		Integer done = claimTx.execute(status -> {
			List<Long> ids = jdbc.queryForList("select id from " + table
					+ " where status = 'PENDING' and next_attempt_at <= ? order by id limit ? for update skip locked",
					Long.class, java.sql.Timestamp.from(clock.instant()), batchSize);
			int ok = 0;
			for (Long id : ids) {
				OutboxEvent event = repository.findById(id).orElseThrow();
				if (deliver(event)) {
					ok++;
				}
			}
			return ok;
		});
		return done == null ? 0 : done;
	}

	/** Delivers everything that is due now, repeatedly - for tests and admin "flush". */
	public int drain() {
		int total = 0;
		int handled;
		do {
			handled = dispatchDue(100);
			total += handled;
		} while (handled > 0);
		return total;
	}

	private boolean deliver(OutboxEvent event) {
		Instant now = clock.instant();
		OutboxHandler handler = handlers.get(event.getEventType());
		if (handler == null) {
			event.setStatus(OutboxEvent.DEAD);
			event.setLastError("No handler for event type " + event.getEventType());
			log.error("Outbox event {} has no handler for type {}", event.getId(), event.getEventType());
			return false;
		}
		try {
			OutboxHandler.Message message = new OutboxHandler.Message(event.getId(), event.getEventType(),
					event.getAggregateType(), event.getAggregateId(), jsonMapper.readValue(event.getPayload(), MAP));
			handlerTx.executeWithoutResult(status -> handler.handle(message));
			event.setStatus(OutboxEvent.DONE);
			event.setProcessedAt(now);
			event.setAttempts(event.getAttempts() + 1);
			return true;
		} catch (RuntimeException e) {
			int attempts = event.getAttempts() + 1;
			event.setAttempts(attempts);
			String error = e.getClass().getSimpleName() + ": " + e.getMessage();
			event.setLastError(error.length() > 1000 ? error.substring(0, 1000) : error);
			if (attempts >= maxAttempts) {
				event.setStatus(OutboxEvent.DEAD);
				log.error("Outbox event {} ({}) failed {} times, parked as DEAD", event.getId(), event.getEventType(),
						attempts, e);
			} else {
				// 2s, 4s, 8s ... capped at one hour.
				long backoff = Math.min(3600, 1L << Math.min(attempts, 12));
				event.setNextAttemptAt(now.plus(Duration.ofSeconds(backoff)));
				log.warn("Outbox event {} ({}) failed, retry {} in {}s: {}", event.getId(), event.getEventType(),
						attempts, backoff, e.getMessage());
			}
			return false;
		}
	}
}
