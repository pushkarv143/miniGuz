package com.miniGaj.com.iam.config;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** All IAM tunables, bound from {@code iam.*}. Secrets come from environment variables. */
@ConfigurationProperties(prefix = "iam")
public record IamProperties(
		@DefaultValue Password password,
		@DefaultValue Lockout lockout,
		@DefaultValue Bootstrap bootstrap,
		@DefaultValue Jwt jwt,
		@DefaultValue Login login,
		@DefaultValue Tokens tokens,
		@DefaultValue Links links,
		@DefaultValue Mail mail,
		@DefaultValue Authorization authorization,
		@DefaultValue Google google,
		@DefaultValue RateLimit rateLimit,
		@DefaultValue Cors cors,
		@DefaultValue RefreshCookie refreshCookie,
		@DefaultValue Maintenance maintenance) {

	/**
	 * Limits on sensitive endpoints. {@code rules} overrides the built-in defaults,
	 * e.g. {@code iam.rate-limit.rules.login=10/1m} (permits / window).
	 */
	public record RateLimit(
			@DefaultValue("true") boolean enabled,
			Map<String, String> rules) {
	}

	/** Origins allowed in addition to links.frontend-url and links.admin-frontend-url. */
	public record Cors(List<String> extraAllowedOrigins) {
	}

	/** Refresh token delivered as an HttpOnly cookie (browser clients). */
	public record RefreshCookie(
			@DefaultValue("true") boolean enabled,
			@DefaultValue("mg_refresh") String name,
			@DefaultValue("true") boolean secure,
			/** Strict works when frontend and API share a site (e.g. app.x.com + api.x.com, or localhost). */
			@DefaultValue("Strict") String sameSite,
			/** Also return the refresh token in the JSON body (mobile / non-browser clients). */
			@DefaultValue("true") boolean includeInBody) {
	}

	/** Nightly cleanup of expired security data. Audit logs are never purged. */
	public record Maintenance(
			@DefaultValue("0 30 3 * * *") String cron,
			/** Keep used / expired one-time tokens this long (for investigations), then delete. */
			@DefaultValue("7d") Duration tokenRetention,
			/** Keep ended (revoked / expired) sessions this long. */
			@DefaultValue("30d") Duration sessionRetention,
			@DefaultValue("180d") Duration loginAttemptRetention) {
	}

	/** Google OAuth 2.0 / OpenID Connect. Disabled until client id, secret and redirect URI are set. */
	public record Google(
			String clientId,
			String clientSecret,
			/** Must exactly match an authorized redirect URI of the Google OAuth client. */
			String redirectUri,
			@DefaultValue("https://accounts.google.com/o/oauth2/v2/auth") String authorizationUri,
			@DefaultValue("https://oauth2.googleapis.com/token") String tokenUri,
			@DefaultValue("https://www.googleapis.com/oauth2/v3/certs") String jwkSetUri,
			/** Send the state cookie only over HTTPS. Turn off for plain-http localhost only. */
			@DefaultValue("true") boolean cookieSecure,
			@DefaultValue("10m") Duration stateTtl,
			@DefaultValue("60s") Duration loginCodeTtl) {

		public boolean enabled() {
			return notBlank(clientId) && notBlank(clientSecret) && notBlank(redirectUri);
		}

		private static boolean notBlank(String value) {
			return value != null && !value.isBlank();
		}
	}

	public record Authorization(
			/** Upper bound on how long a permission change can go unnoticed if an eviction is missed. */
			@DefaultValue("5m") Duration cacheTtl,
			@DefaultValue("10000") long cacheMaxSize,
			/** Fail startup when an /api/v1 endpoint has no authorization rule (default deny for new code). */
			@DefaultValue("true") boolean enforceEndpointRules) {
	}

	/** Lifetimes of the single-use tokens sent by email. */
	public record Tokens(
			@DefaultValue("24h") Duration emailVerificationTtl,
			@DefaultValue("30m") Duration passwordResetTtl,
			@DefaultValue("72h") Duration invitationTtl) {
	}

	/** Frontend base URLs used to build links in emails. */
	public record Links(
			@DefaultValue("http://localhost:3000") String frontendUrl,
			@DefaultValue("http://localhost:3001") String adminFrontendUrl) {
	}

	public record Mail(
			/** Sender address; blank falls back to spring.mail.username. */
			String from) {
	}

	public record Jwt(
			/** Base64 HMAC key, at least 32 bytes. Required. */
			String secret,
			@DefaultValue("15m") Duration accessTokenTtl,
			/** Sliding: each refresh extends the session by this much. */
			@DefaultValue("30d") Duration refreshTokenTtl,
			@DefaultValue("minigaj") String issuer) {
	}

	public record Login(
			/** Customers must verify their email before they can log in. */
			@DefaultValue("true") boolean requireEmailVerification) {
	}

	public record Password(
			@DefaultValue("10") int minLength,
			@DefaultValue("128") int maxLength,
			/** How many previous passwords may not be reused. */
			@DefaultValue("5") int historyCount) {
	}

	public record Lockout(
			@DefaultValue("5") int maxFailedAttempts,
			@DefaultValue("15m") Duration lockDuration) {
	}

	/** First SUPER_ADMIN, created once at startup when no SUPER_ADMIN exists. */
	public record Bootstrap(
			String adminEmail,
			String adminPassword,
			@DefaultValue("Super") String adminFirstName,
			@DefaultValue("Admin") String adminLastName) {
	}
}
