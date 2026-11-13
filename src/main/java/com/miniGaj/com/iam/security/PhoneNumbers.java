package com.miniGaj.com.iam.security;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Normalizes phone numbers to E.164 ({@code +<country><number>}), so the same
 * phone typed as "98765 43210", "09876543210" or "+91-98765-43210" is one login id.
 */
public final class PhoneNumbers {

	private static final Pattern SEPARATORS = Pattern.compile("[\\s\\-().]");
	private static final Pattern E164 = Pattern.compile("^\\+[1-9][0-9]{7,14}$");
	/** Indian mobile numbers start with 6-9. */
	private static final Pattern INDIAN_MOBILE = Pattern.compile("^[6-9][0-9]{9}$");

	private PhoneNumbers() {
	}

	/** @return the E.164 form, or empty when the input is not a plausible phone number */
	public static Optional<String> normalize(String raw, String defaultCountryCode) {
		if (raw == null) {
			return Optional.empty();
		}
		String digits = SEPARATORS.matcher(raw.trim()).replaceAll("");
		if (digits.startsWith("00")) {
			digits = "+" + digits.substring(2);
		}
		if (!digits.startsWith("+")) {
			if (digits.startsWith("0")) {
				digits = digits.substring(1); // national trunk prefix
			}
			if ("91".equals(defaultCountryCode) && digits.length() == 12 && digits.startsWith("91")
					&& INDIAN_MOBILE.matcher(digits.substring(2)).matches()) {
				digits = digits.substring(2); // "91" typed without "+"
			}
			if ("91".equals(defaultCountryCode) && !INDIAN_MOBILE.matcher(digits).matches()) {
				return Optional.empty();
			}
			digits = "+" + defaultCountryCode + digits;
		}
		if (!E164.matcher(digits).matches()) {
			return Optional.empty();
		}
		if (digits.startsWith("+91") && !INDIAN_MOBILE.matcher(digits.substring(3)).matches()) {
			return Optional.empty();
		}
		return Optional.of(digits);
	}

	/** "+919876543210" -> "+91******3210", for logs and messages. */
	public static String mask(String phone) {
		if (phone == null || phone.length() < 7) {
			return "***";
		}
		return phone.substring(0, 3) + "*".repeat(phone.length() - 7) + phone.substring(phone.length() - 4);
	}
}
