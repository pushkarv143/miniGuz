package com.miniGaj.com.iam.mail;

/** A plain-text email. {@code kind} lets tests and logs tell emails apart without parsing text. */
public record EmailMessage(Kind kind, String to, String subject, String body) {

	public enum Kind {
		EMAIL_VERIFICATION, PASSWORD_RESET, INVITATION,
		/** Business notifications (bookings, payments, KYC decisions...) sent through the outbox. */
		NOTIFICATION
	}
}
