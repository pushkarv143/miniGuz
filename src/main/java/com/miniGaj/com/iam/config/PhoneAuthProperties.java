package com.miniGaj.com.iam.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Phone sign-in: OTP codes, the sign-up hand-off and trusted-device PINs, bound
 * from {@code iam.phone.*}.
 */
@ConfigurationProperties(prefix = "iam.phone")
public record PhoneAuthProperties(
		/**
		 * SMS delivery: {@code none} disables every OTP endpoint (503), {@code log}
		 * writes the message - including the code - to the application log. Use
		 * {@code log} for local development only.
		 */
		@DefaultValue("none") String smsProvider,
		/** Country calling code assumed for numbers given without one (India). */
		@DefaultValue("91") String defaultCountryCode,
		@DefaultValue("6") int otpLength,
		@DefaultValue("5m") Duration otpTtl,
		/** Wrong codes allowed per challenge before it is discarded. */
		@DefaultValue("5") int otpMaxAttempts,
		/** How long a verified-but-unknown number may take to finish sign-up. */
		@DefaultValue("15m") Duration signupTokenTtl,
		@DefaultValue("5") int maxDevicesPerUser,
		/** Wrong PINs allowed before the device is revoked and a full login is needed. */
		@DefaultValue("5") int pinMaxAttempts,
		/** Registering a device needs a session at most this old. */
		@DefaultValue("15m") Duration freshLoginWindow) {

	public boolean smsEnabled() {
		return smsProvider != null && !smsProvider.isBlank() && !"none".equalsIgnoreCase(smsProvider);
	}
}
