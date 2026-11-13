package com.miniGaj.com.iam.mail;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * Development stand-in for SMTP: the whole email, links included, is written to the
 * log so invitations and verification links work on a machine without a mail server.
 * Only active when {@code iam.mail.provider=log}; never use it where real users sign up.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "iam.mail.provider", havingValue = "log")
public class LoggingEmailGateway implements EmailGateway {

	@Override
	public void send(EmailMessage message) {
		log.warn("[DEV EMAIL - not delivered] {} to {}: {}\n{}", message.kind(), message.to(), message.subject(),
				message.body());
	}
}
