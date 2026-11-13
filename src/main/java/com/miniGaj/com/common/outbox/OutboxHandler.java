package com.miniGaj.com.common.outbox;

import java.util.Map;

/**
 * Consumer of one outbox event type. Runs after the producing transaction committed,
 * in its own transaction, possibly more than once (retries, a crash between "handled"
 * and "marked done") - so handlers must be idempotent.
 */
public interface OutboxHandler {

	/** The event type this handler consumes; exactly one handler per type. */
	String eventType();

	void handle(Message message);

	record Message(long id, String eventType, String aggregateType, String aggregateId, Map<String, Object> payload) {

		public String text(String key) {
			Object value = payload.get(key);
			return value == null ? null : value.toString();
		}

		public Long number(String key) {
			Object value = payload.get(key);
			return value == null ? null : value instanceof Number n ? n.longValue() : Long.valueOf(value.toString());
		}
	}
}
