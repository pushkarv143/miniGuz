package com.miniGaj.com.iam.enums;

public enum LoginMethod {
	PASSWORD, GOOGLE,
	/** One-time code sent to a verified phone. */
	OTP,
	/** Quick-login PIN on a trusted device (the app's M-PIN). */
	DEVICE_PIN
}
