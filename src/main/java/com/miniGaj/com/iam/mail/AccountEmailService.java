package com.miniGaj.com.iam.mail;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.UserType;

import lombok.RequiredArgsConstructor;

/**
 * Builds account emails and hands them to the {@link EmailGateway} only after
 * the surrounding transaction commits - a rolled-back request never sends a
 * link to a token that does not exist.
 */
@Service
@RequiredArgsConstructor
public class AccountEmailService {

	private final ApplicationEventPublisher events;
	private final EmailGateway emailGateway;
	private final IamProperties properties;

	public void sendEmailVerification(AppUser user, String token) {
		String link = link(properties.links().frontendUrl(), "/verify-email", token);
		queue(new EmailMessage(EmailMessage.Kind.EMAIL_VERIFICATION, user.getEmail(),
				"Verify your email address",
				"Hi " + user.getFirstName() + ",\n\n"
						+ "Please confirm your email address by opening this link:\n" + link + "\n\n"
						+ "The link expires in " + hours(properties.tokens().emailVerificationTtl().toHours()) + ".\n"
						+ "If you did not create an account, you can ignore this email.\n\n"
						+ "MiniGaj Team"));
	}

	public void sendPasswordReset(AppUser user, String token) {
		String base = user.getUserType() == UserType.BACK_OFFICE
				? properties.links().adminFrontendUrl()
				: properties.links().frontendUrl();
		String link = link(base, "/reset-password", token);
		queue(new EmailMessage(EmailMessage.Kind.PASSWORD_RESET, user.getEmail(),
				"Reset your password",
				"Hi " + user.getFirstName() + ",\n\n"
						+ "We received a request to reset your password. Open this link to choose a new one:\n" + link
						+ "\n\nThe link expires in " + properties.tokens().passwordResetTtl().toMinutes() + " minutes"
						+ " and can be used once.\n"
						+ "If you did not ask for this, ignore this email - your password stays the same.\n\n"
						+ "MiniGaj Team"));
	}

	public void sendInvitation(AppUser user, String token) {
		String link = link(properties.links().adminFrontendUrl(), "/activate-account", token);
		queue(new EmailMessage(EmailMessage.Kind.INVITATION, user.getEmail(),
				"You have been invited to the MiniGaj Admin Portal",
				"Hi " + user.getFirstName() + ",\n\n"
						+ "You have been invited to the Real Estate Admin Portal.\n\n"
						+ "Activate your account and set your password:\n" + link + "\n\n"
						+ "The invitation expires in " + hours(properties.tokens().invitationTtl().toHours()) + ".\n\n"
						+ "MiniGaj Team"));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void onCommitted(EmailMessage message) {
		emailGateway.send(message);
	}

	private void queue(EmailMessage message) {
		events.publishEvent(message);
	}

	private static String link(String base, String path, String token) {
		String trimmed = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
		return trimmed + path + "?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
	}

	private static String hours(long hours) {
		return hours == 1 ? "1 hour" : hours + " hours";
	}
}
