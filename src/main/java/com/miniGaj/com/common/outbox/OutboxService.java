package com.miniGaj.com.common.outbox;

import java.time.Clock;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/** Records side effects of a business change, in the same transaction as the change. */
@Service
@RequiredArgsConstructor
public class OutboxService {

	private final OutboxEventRepository repository;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	/**
	 * Must be called inside the business transaction: the event exists exactly when
	 * the change it describes was committed.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public OutboxEvent publish(String eventType, String aggregateType, Object aggregateId, Map<String, ?> payload) {
		OutboxEvent event = new OutboxEvent();
		event.setEventType(eventType);
		event.setAggregateType(aggregateType);
		event.setAggregateId(String.valueOf(aggregateId));
		event.setPayload(jsonMapper.writeValueAsString(payload));
		event.setCreatedAt(clock.instant());
		event.setNextAttemptAt(clock.instant());
		return repository.save(event);
	}
}
