package com.miniGaj.com.iam.sms;

/**
 * Delivers an SMS. Implementations must never throw back into the caller.
 * A real provider (MSG91, Twilio, AWS SNS...) is one more implementation of this.
 */
public interface SmsGateway {

	void send(SmsMessage message);
}
