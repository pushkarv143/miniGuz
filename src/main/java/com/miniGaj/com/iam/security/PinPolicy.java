package com.miniGaj.com.iam.security;

import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;

/** Device PINs: 4-6 digits, not one repeated digit and not a straight run (1234, 9876). */
public final class PinPolicy {

	private PinPolicy() {
	}

	/** @throws ApiException WEAK_PIN */
	public static void validate(String pin) {
		if (!isAcceptable(pin)) {
			throw new ApiException(ErrorCode.WEAK_PIN);
		}
	}

	public static boolean isAcceptable(String pin) {
		if (pin == null || !pin.matches("^[0-9]{4,6}$")) {
			return false;
		}
		boolean allSame = pin.chars().distinct().count() == 1;
		return !allSame && !isRun(pin, 1) && !isRun(pin, -1);
	}

	private static boolean isRun(String pin, int step) {
		for (int i = 1; i < pin.length(); i++) {
			if (pin.charAt(i) - pin.charAt(i - 1) != step) {
				return false;
			}
		}
		return true;
	}
}
