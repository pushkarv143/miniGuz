package com.miniGaj.com.iam.support;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import com.miniGaj.com.iam.config.IamProperties;

/** IamProperties with the application defaults, for unit tests that do not start Spring. */
public final class TestProperties {

	/** Test-only HMAC key (48 bytes, base64) - not a secret. */
	public static final String JWT_SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtZm9yLWludGVncmF0aW9uLXRlc3RzLTAxMjM0NTY3";

	private TestProperties() {
	}

	public static IamProperties defaults() {
		return new IamProperties(
				new IamProperties.Password(10, 128, 5),
				new IamProperties.Lockout(5, Duration.ofMinutes(15)),
				new IamProperties.Bootstrap(null, null, "Super", "Admin"),
				new IamProperties.Jwt(JWT_SECRET, Duration.ofMinutes(15), Duration.ofDays(30), "minigaj"),
				new IamProperties.Login(true),
				new IamProperties.Tokens(Duration.ofHours(24), Duration.ofMinutes(30), Duration.ofHours(72)),
				new IamProperties.Links("http://localhost:3000", "http://localhost:3001"),
				new IamProperties.Mail(null),
				new IamProperties.Authorization(Duration.ofMinutes(5), 100, true),
				new IamProperties.Google("test-client-id", "test-client-secret",
						"http://localhost:9090/api/v1/auth/google/callback",
						"https://accounts.google.com/o/oauth2/v2/auth", "https://oauth2.googleapis.com/token",
						"https://www.googleapis.com/oauth2/v3/certs", false, Duration.ofMinutes(10),
						Duration.ofSeconds(60)),
				new IamProperties.RateLimit(true, Map.of()),
				new IamProperties.Cors(List.of()),
				new IamProperties.RefreshCookie(true, "mg_refresh", false, "Strict", true),
				new IamProperties.Maintenance("0 30 3 * * *", Duration.ofDays(7), Duration.ofDays(30),
						Duration.ofDays(180)));
	}
}
