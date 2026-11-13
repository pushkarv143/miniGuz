package com.miniGaj.com.iam.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.support.TestProperties;

/** Access-token issuing and every way a token can be forged or stale. */
class JwtServiceTest {

	private final JwtService jwt = new JwtService(TestProperties.defaults(), Clock.systemUTC());
	private final AppUser user = user();
	private final UUID session = UUID.randomUUID();

	@Test
	void roundTripCarriesOnlyIdentityClaims() {
		String token = jwt.issueAccessToken(user, session);
		JwtService.AccessTokenClaims claims = jwt.verify(token);

		assertThat(claims).isEqualTo(new JwtService.AccessTokenClaims(42L, UserType.BACK_OFFICE, session, 3));
		String payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
		assertThat(payload).doesNotContain("permission").doesNotContain("role").doesNotContain("@");
		assertThat(jwt.accessTokenTtlSeconds()).isEqualTo(900);
	}

	@Test
	void expiredTokensAreReportedAsExpired() {
		JwtService past = new JwtService(TestProperties.defaults(), Clock.offset(Clock.systemUTC(), Duration.ofHours(-1)));
		assertError(past.issueAccessToken(user, session), ErrorCode.TOKEN_EXPIRED);
	}

	@Test
	void forgedAndMalformedTokensAreInvalid() {
		String token = jwt.issueAccessToken(user, session);
		String[] parts = token.split("\\.");

		// Payload edited to claim another user: signature no longer matches.
		String otherPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
				new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
						.replace("\"sub\":\"42\"", "\"sub\":\"1\"").getBytes(StandardCharsets.UTF_8));
		assertError(parts[0] + "." + otherPayload + "." + parts[2], ErrorCode.TOKEN_INVALID);

		// "alg": "none" - unsigned token.
		String none = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
		assertError(none + "." + parts[1] + ".", ErrorCode.TOKEN_INVALID);

		// Signed with someone else's key.
		IamProperties d = TestProperties.defaults();
		JwtService otherKey = new JwtService(new IamProperties(d.password(), d.lockout(), d.bootstrap(),
				new IamProperties.Jwt(Base64.getEncoder().encodeToString(new byte[48]), d.jwt().accessTokenTtl(),
						d.jwt().refreshTokenTtl(), d.jwt().issuer()),
				d.login(), d.tokens(), d.links(), d.mail(), d.authorization(), d.google(), d.rateLimit(), d.cors(),
				d.refreshCookie(), d.maintenance()), Clock.systemUTC());
		assertError(otherKey.issueAccessToken(user, session), ErrorCode.TOKEN_INVALID);

		assertError("not.a.jwt", ErrorCode.TOKEN_INVALID);
		assertError("", ErrorCode.TOKEN_INVALID);
	}

	@Test
	void tokensFromAnotherIssuerAreRejected() {
		IamProperties d = TestProperties.defaults();
		JwtService otherIssuer = new JwtService(new IamProperties(d.password(), d.lockout(), d.bootstrap(),
				new IamProperties.Jwt(d.jwt().secret(), d.jwt().accessTokenTtl(), d.jwt().refreshTokenTtl(), "someone-else"),
				d.login(), d.tokens(), d.links(), d.mail(), d.authorization(), d.google(), d.rateLimit(), d.cors(),
				d.refreshCookie(), d.maintenance()), Clock.systemUTC());
		assertError(otherIssuer.issueAccessToken(user, session), ErrorCode.TOKEN_INVALID);
	}

	@Test
	void weakOrMissingSecretsFailAtStartup() {
		assertThatThrownBy(() -> serviceWithSecret(null)).hasMessageContaining("JWT_SECRET is not set");
		assertThatThrownBy(() -> serviceWithSecret("c2hvcnQ=")).hasMessageContaining("at least 32 bytes");
		assertThatThrownBy(() -> serviceWithSecret("not base64 !!")).hasMessageContaining("base64");
	}

	private void assertError(String token, ErrorCode expected) {
		assertThatThrownBy(() -> jwt.verify(token))
				.isInstanceOf(ApiException.class)
				.extracting(e -> ((ApiException) e).getErrorCode()).isEqualTo(expected);
	}

	private static JwtService serviceWithSecret(String secret) {
		IamProperties d = TestProperties.defaults();
		return new JwtService(new IamProperties(d.password(), d.lockout(), d.bootstrap(),
				new IamProperties.Jwt(secret, d.jwt().accessTokenTtl(), d.jwt().refreshTokenTtl(), d.jwt().issuer()),
				d.login(), d.tokens(), d.links(), d.mail(), d.authorization(), d.google(), d.rateLimit(), d.cors(),
				d.refreshCookie(), d.maintenance()), Clock.systemUTC());
	}

	private static AppUser user() {
		AppUser user = new AppUser();
		user.setId(42L);
		user.setEmail("rahul@company.com");
		user.setUserType(UserType.BACK_OFFICE);
		user.setTokenVersion(3);
		return user;
	}
}
