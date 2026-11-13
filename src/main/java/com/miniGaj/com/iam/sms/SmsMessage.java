package com.miniGaj.com.iam.sms;

/**
 * One text message. {@code code} is kept separately from the text so gateways that
 * use provider-side OTP templates (DLT in India) can send it as a template variable.
 */
public record SmsMessage(Kind kind, String to, String text, String code) {

	public enum Kind {
		LOGIN_OTP, VERIFY_PHONE_OTP,
		/** Business notifications sent through the outbox. */
		NOTIFICATION
	}
}
