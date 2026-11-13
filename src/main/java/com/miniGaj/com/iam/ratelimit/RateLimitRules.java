package com.miniGaj.com.iam.ratelimit;

import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.boot.convert.DurationStyle;
import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.ratelimit.RateLimiter.Limit;

/**
 * Named limits ("permits/window"), defaults below, each overridable with
 * {@code iam.rate-limit.rules.<name>=<permits>/<duration>}.
 * Per-IP rules guard endpoints; per-email rules stop flooding one inbox.
 */
@Component
public class RateLimitRules {

	public static final String LOGIN = "login";
	public static final String REGISTER = "register";
	public static final String PASSWORD_FORGOT = "password-forgot";
	public static final String PASSWORD_RESET = "password-reset";
	public static final String PASSWORD_CHANGE = "password-change";
	public static final String EMAIL_VERIFY = "email-verify";
	public static final String EMAIL_RESEND = "email-resend";
	public static final String REFRESH = "refresh";
	public static final String INVITATION = "invitation";
	public static final String GOOGLE = "google";
	public static final String PASSWORD_FORGOT_PER_EMAIL = "password-forgot-per-email";
	public static final String EMAIL_RESEND_PER_EMAIL = "email-resend-per-email";
	public static final String OTP_SEND = "otp-send";
	public static final String OTP_VERIFY = "otp-verify";
	public static final String PIN_LOGIN = "pin-login";
	/** Per phone, regardless of IP: stops SMS flooding (and SMS bills). */
	public static final String OTP_SEND_PER_PHONE = "otp-send-per-phone";
	/** Per phone: minimum gap between two codes. */
	public static final String OTP_RESEND_PER_PHONE = "otp-resend-per-phone";

	private static final Map<String, String> DEFAULTS = Map.ofEntries(
			Map.entry(LOGIN, "10/1m"),
			Map.entry(REGISTER, "5/10m"),
			Map.entry(PASSWORD_FORGOT, "5/15m"),
			Map.entry(PASSWORD_RESET, "10/15m"),
			Map.entry(PASSWORD_CHANGE, "10/15m"),
			Map.entry(EMAIL_VERIFY, "20/15m"),
			Map.entry(EMAIL_RESEND, "5/15m"),
			Map.entry(REFRESH, "60/1m"),
			Map.entry(INVITATION, "20/15m"),
			Map.entry(GOOGLE, "30/1m"),
			Map.entry(PASSWORD_FORGOT_PER_EMAIL, "3/1h"),
			Map.entry(EMAIL_RESEND_PER_EMAIL, "3/1h"),
			Map.entry(OTP_SEND, "10/10m"),
			Map.entry(OTP_VERIFY, "30/10m"),
			Map.entry(PIN_LOGIN, "20/10m"),
			Map.entry(OTP_SEND_PER_PHONE, "5/1h"),
			Map.entry(OTP_RESEND_PER_PHONE, "1/30s"));

	private static final String AUTH = "/api/v1/auth";

	/** Which per-IP rule guards which endpoint. */
	private static final Map<String, String> PATHS = Map.ofEntries(
			Map.entry(AUTH + "/login", LOGIN),
			Map.entry(AUTH + "/backoffice/login", LOGIN),
			Map.entry(AUTH + "/customer/register", REGISTER),
			Map.entry(AUTH + "/password/forgot", PASSWORD_FORGOT),
			Map.entry(AUTH + "/password/reset", PASSWORD_RESET),
			Map.entry(AUTH + "/password/change", PASSWORD_CHANGE),
			Map.entry(AUTH + "/email/verify", EMAIL_VERIFY),
			Map.entry(AUTH + "/email/resend-verification", EMAIL_RESEND),
			Map.entry(AUTH + "/refresh", REFRESH),
			Map.entry(AUTH + "/invitation/validate", INVITATION),
			Map.entry(AUTH + "/invitation/accept", INVITATION),
			Map.entry(AUTH + "/google", GOOGLE),
			Map.entry(AUTH + "/google/callback", GOOGLE),
			Map.entry(AUTH + "/google/exchange", GOOGLE),
			Map.entry(AUTH + "/otp/send", OTP_SEND),
			Map.entry(AUTH + "/phone/send", OTP_SEND),
			Map.entry(AUTH + "/otp/verify", OTP_VERIFY),
			Map.entry(AUTH + "/phone/verify", OTP_VERIFY),
			Map.entry(AUTH + "/otp/register", REGISTER),
			Map.entry(AUTH + "/pin-login", PIN_LOGIN));

	private final boolean enabled;
	private final Map<String, Limit> limits;

	public RateLimitRules(IamProperties properties) {
		this.enabled = properties.rateLimit().enabled();
		Map<String, String> merged = new LinkedHashMap<>(DEFAULTS);
		if (properties.rateLimit().rules() != null) {
			properties.rateLimit().rules().forEach((name, spec) -> {
				if (!DEFAULTS.containsKey(name)) {
					throw new IllegalStateException("Unknown rate-limit rule '" + name + "'. Known: " + DEFAULTS.keySet());
				}
				merged.put(name, spec);
			});
		}
		Map<String, Limit> parsed = new HashMap<>();
		merged.forEach((name, spec) -> parsed.put(name, parse(name, spec)));
		this.limits = Map.copyOf(parsed);
	}

	public boolean enabled() {
		return enabled;
	}

	public Limit get(String name) {
		return limits.get(name);
	}

	/** The per-IP rule for a request path, if the endpoint is rate limited. */
	public Optional<String> ruleForPath(String path) {
		return Optional.ofNullable(PATHS.get(path));
	}

	private static Limit parse(String name, String spec) {
		String[] parts = spec.split("/", 2);
		try {
			int permits = Integer.parseInt(parts[0].trim());
			Duration window = DurationStyle.detectAndParse(parts[1].trim());
			if (permits < 1 || window.isZero() || window.isNegative()) {
				throw new IllegalArgumentException();
			}
			return new Limit(permits, window);
		} catch (RuntimeException e) {
			throw new IllegalStateException("Invalid rate-limit rule " + name + "=" + spec + " (expected e.g. 10/1m)", e);
		}
	}
}
