package com.miniGaj.com.iam.sms;

import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.security.PhoneNumbers;

import lombok.extern.slf4j.Slf4j;

/**
 * Development stand-in for an SMS provider: the message is written to the log.
 * Only reachable when {@code iam.phone.sms-provider=log}; with {@code none} the OTP
 * endpoints refuse to send at all.
 */
@Slf4j
@Component
public class LoggingSmsGateway implements SmsGateway {

	@Override
	public void send(SmsMessage message) {
		log.warn("[DEV SMS - not delivered] {} to {}: {}", message.kind(), PhoneNumbers.mask(message.to()), message.text());
	}
}
