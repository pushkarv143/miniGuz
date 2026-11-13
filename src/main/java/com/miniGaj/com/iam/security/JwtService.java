package com.miniGaj.com.iam.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

/**
 * Issues and verifies short-lived HS256 access tokens. Tokens carry identity
 * only (no permissions): permissions are resolved server-side per request so
 * changes take effect immediately.
 */
@Component
public class JwtService {

	public static final String CLAIM_USER_TYPE = "userType";
	public static final String CLAIM_SESSION_ID = "sessionId";
	public static final String CLAIM_TOKEN_VERSION = "tokenVersion";

	private static final int MIN_KEY_BYTES = 32;
	private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);

	private final NimbusJwtEncoder encoder;
	private final NimbusJwtDecoder decoder;
	private final IamProperties.Jwt config;
	private final Clock clock;

	public JwtService(IamProperties properties, Clock clock) {
		this.config = properties.jwt();
		this.clock = clock;

		SecretKey key = new SecretKeySpec(decodeSecret(config.secret()), "HmacSHA256");
		this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));

		JwtTimestampValidator timestamps = new JwtTimestampValidator(CLOCK_SKEW);
		timestamps.setClock(clock);
		this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
		this.decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps,
				new JwtIssuerValidator(config.issuer())));
	}

	public record AccessTokenClaims(Long userId, UserType userType, UUID sessionId, int tokenVersion) {
	}

	public String issueAccessToken(AppUser user, UUID sessionId) {
		Instant now = clock.instant();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(config.issuer())
				.subject(user.getId().toString())
				.id(UUID.randomUUID().toString())
				.issuedAt(now)
				.expiresAt(now.plus(config.accessTokenTtl()))
				.claim(CLAIM_USER_TYPE, user.getUserType().name())
				.claim(CLAIM_SESSION_ID, sessionId.toString())
				.claim(CLAIM_TOKEN_VERSION, user.getTokenVersion())
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	public long accessTokenTtlSeconds() {
		return config.accessTokenTtl().toSeconds();
	}

	/** @throws ApiException TOKEN_EXPIRED or TOKEN_INVALID */
	public AccessTokenClaims verify(String token) {
		Jwt jwt;
		try {
			jwt = decoder.decode(token);
		} catch (JwtValidationException e) {
			boolean expired = e.getErrors().stream()
					.anyMatch(error -> error.getDescription() != null && error.getDescription().contains("expired"));
			throw new ApiException(expired ? ErrorCode.TOKEN_EXPIRED : ErrorCode.TOKEN_INVALID);
		} catch (JwtException e) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
		try {
			return new AccessTokenClaims(
					Long.valueOf(jwt.getSubject()),
					UserType.valueOf(jwt.getClaimAsString(CLAIM_USER_TYPE)),
					UUID.fromString(jwt.getClaimAsString(CLAIM_SESSION_ID)),
					((Number) jwt.getClaims().get(CLAIM_TOKEN_VERSION)).intValue());
		} catch (RuntimeException e) {
			// Signed by us but structurally wrong - treat as invalid, never as anonymous.
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
	}

	private static byte[] decodeSecret(String secret) {
		if (secret == null || secret.isBlank()) {
			throw new IllegalStateException("JWT_SECRET is not set (base64, at least " + MIN_KEY_BYTES + " bytes)");
		}
		byte[] key;
		try {
			key = Base64.getDecoder().decode(secret.trim());
		} catch (IllegalArgumentException e) {
			throw new IllegalStateException("JWT_SECRET must be base64", e);
		}
		if (key.length < MIN_KEY_BYTES) {
			throw new IllegalStateException("JWT_SECRET must decode to at least " + MIN_KEY_BYTES + " bytes");
		}
		return key;
	}
}
