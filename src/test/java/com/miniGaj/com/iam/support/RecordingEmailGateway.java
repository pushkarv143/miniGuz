package com.miniGaj.com.iam.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.miniGaj.com.iam.mail.EmailGateway;
import com.miniGaj.com.iam.mail.EmailMessage;

/** Captures emails instead of sending them, so tests can follow the links like a user would. */
public class RecordingEmailGateway implements EmailGateway {

	private static final Pattern TOKEN = Pattern.compile("[?&]token=([A-Za-z0-9_-]+)");
	private static final Pattern LINK = Pattern.compile("(https?://\\S+)");

	private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();

	@Override
	public void send(EmailMessage message) {
		sent.add(message);
	}

	public void clear() {
		sent.clear();
	}

	public List<EmailMessage> sentTo(String email, EmailMessage.Kind kind) {
		return sent.stream().filter(m -> m.to().equalsIgnoreCase(email) && m.kind() == kind).toList();
	}

	public EmailMessage last(String email, EmailMessage.Kind kind) {
		List<EmailMessage> messages = sentTo(email, kind);
		if (messages.isEmpty()) {
			throw new AssertionError("No " + kind + " email was sent to " + email);
		}
		return messages.get(messages.size() - 1);
	}

	public String lastToken(String email, EmailMessage.Kind kind) {
		Matcher matcher = TOKEN.matcher(last(email, kind).body());
		if (!matcher.find()) {
			throw new AssertionError("No token link in " + kind + " email to " + email);
		}
		return matcher.group(1);
	}

	public String lastLink(String email, EmailMessage.Kind kind) {
		Matcher matcher = LINK.matcher(last(email, kind).body());
		if (!matcher.find()) {
			throw new AssertionError("No link in " + kind + " email to " + email);
		}
		return matcher.group(1);
	}
}
