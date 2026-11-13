package com.miniGaj.com.iam.sms;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import lombok.RequiredArgsConstructor;

/**
 * Hands messages to the {@link SmsGateway} only after the surrounding transaction
 * commits - a rolled-back request never texts a code that was not stored.
 */
@Service
@RequiredArgsConstructor
public class SmsDispatcher {

	private final ApplicationEventPublisher events;
	private final SmsGateway smsGateway;

	public void queue(SmsMessage message) {
		events.publishEvent(message);
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void onCommitted(SmsMessage message) {
		smsGateway.send(message);
	}
}
