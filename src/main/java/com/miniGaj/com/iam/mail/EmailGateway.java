package com.miniGaj.com.iam.mail;

/** Delivers an email. Implementations must never throw back into the caller. */
public interface EmailGateway {

	void send(EmailMessage message);
}
