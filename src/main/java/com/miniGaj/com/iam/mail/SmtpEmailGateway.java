package com.miniGaj.com.iam.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.config.IamProperties;

import lombok.extern.slf4j.Slf4j;

/**
 * Sends through the configured SMTP server, asynchronously: request latency
 * must not depend on whether an email was sent (that would reveal which
 * addresses have accounts), and an SMTP outage must not fail the request.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "iam.mail.provider", havingValue = "smtp", matchIfMissing = true)
public class SmtpEmailGateway implements EmailGateway {

	private final JavaMailSender mailSender;
	private final String from;

	public SmtpEmailGateway(JavaMailSender mailSender, IamProperties properties,
			@Value("${spring.mail.username:}") String smtpUsername) {
		this.mailSender = mailSender;
		String configured = properties.mail().from();
		this.from = configured == null || configured.isBlank() ? smtpUsername : configured;
	}

	@Async
	@Override
	public void send(EmailMessage message) {
		try {
			SimpleMailMessage mail = new SimpleMailMessage();
			if (from != null && !from.isBlank()) {
				mail.setFrom(from);
			}
			mail.setTo(message.to());
			mail.setSubject(message.subject());
			mail.setText(message.body());
			mailSender.send(mail);
			log.info("Sent {} email to {}", message.kind(), message.to());
		} catch (Exception e) {
			log.error("Failed to send {} email to {}: {}", message.kind(), message.to(), e.getMessage());
		}
	}
}
