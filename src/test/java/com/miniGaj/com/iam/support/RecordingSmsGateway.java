package com.miniGaj.com.iam.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.miniGaj.com.iam.sms.SmsGateway;
import com.miniGaj.com.iam.sms.SmsMessage;

/** Captures text messages instead of sending them, so tests can read the codes. */
public class RecordingSmsGateway implements SmsGateway {

	private final List<SmsMessage> sent = new CopyOnWriteArrayList<>();

	@Override
	public void send(SmsMessage message) {
		sent.add(message);
	}

	public List<SmsMessage> sent() {
		return List.copyOf(sent);
	}

	/** The latest one-time code texted to {@code phone} (E.164). */
	public String lastCode(String phone) {
		for (int i = sent.size() - 1; i >= 0; i--) {
			if (sent.get(i).to().equals(phone) && sent.get(i).code() != null) {
				return sent.get(i).code();
			}
		}
		throw new AssertionError("No SMS was sent to " + phone + "; sent: " + sent);
	}

	public void clear() {
		sent.clear();
	}
}
