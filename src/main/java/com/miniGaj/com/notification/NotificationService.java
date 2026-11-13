package com.miniGaj.com.notification;

import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.miniGaj.com.common.outbox.OutboxHandler;
import com.miniGaj.com.common.outbox.OutboxService;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.mail.EmailGateway;
import com.miniGaj.com.iam.mail.EmailMessage;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.sms.SmsGateway;
import com.miniGaj.com.iam.sms.SmsMessage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Business notifications ("your booking is confirmed", "KYC approved"...). Queued
 * in the outbox inside the business transaction, delivered after commit with
 * retries, by email and/or SMS depending on what the user has.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService implements OutboxHandler {

	public static final String EVENT_TYPE = "NOTIFY_USER";

	private final OutboxService outboxService;
	private final AppUserRepository userRepository;
	private final EmailGateway emailGateway;
	private final SmsGateway smsGateway;

	/**
	 * Queues a notification to a user. Call inside the business transaction.
	 *
	 * @param smsText short text for SMS (null = email only)
	 */
	public void notifyUser(Long userId, String subject, String body, String smsText, String aggregateType,
			Object aggregateId) {
		Map<String, Object> payload = new HashMap<>();
		payload.put("userId", userId);
		payload.put("subject", subject);
		payload.put("body", body);
		if (smsText != null) {
			payload.put("sms", smsText);
		}
		outboxService.publish(EVENT_TYPE, aggregateType, aggregateId, payload);
	}

	@Override
	public String eventType() {
		return EVENT_TYPE;
	}

	@Override
	public void handle(Message message) {
		AppUser user = userRepository.findById(message.number("userId")).orElse(null);
		if (user == null) {
			log.info("Notification {} skipped: user {} no longer exists", message.id(), message.text("userId"));
			return;
		}
		if (user.getEmail() != null) {
			emailGateway.send(new EmailMessage(EmailMessage.Kind.NOTIFICATION, user.getEmail(), message.text("subject"),
					"Hi " + user.getFirstName() + ",\n\n" + message.text("body") + "\n\nMiniGaj Team"));
		}
		String sms = message.text("sms");
		if (sms != null && user.getPhone() != null && user.isPhoneVerified()) {
			smsGateway.send(new SmsMessage(SmsMessage.Kind.NOTIFICATION, user.getPhone(), sms, null));
		}
	}
}
