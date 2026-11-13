package com.miniGaj.com.iam.google;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Verifies Google ID tokens per OpenID Connect: RS256 signature against Google's
 * published keys, issuer, audience (our client id), expiry, nonce and a verified email.
 */
public class GoogleIdTokenVerifier {

	private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");

	private final NimbusJwtDecoder decoder;

	/** @param decoder signature-checking decoder (Google JWKS in production, a test key in tests) */
	public GoogleIdTokenVerifier(NimbusJwtDecoder decoder, String clientId) {
		this.decoder = decoder;
		OAuth2TokenValidator<Jwt> issuer = jwt -> ISSUERS.contains(jwt.getClaimAsString("iss"))
				? OAuth2TokenValidatorResult.success()
				: OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Unexpected issuer", null));
		OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>("aud",
				aud -> aud != null && aud.contains(clientId));
		this.decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
				new JwtTimestampValidator(Duration.ofSeconds(60)), issuer, audience));
	}

	public GoogleIdentity verify(String idToken, String expectedNonce) {
		Jwt jwt;
		try {
			jwt = decoder.decode(idToken);
		} catch (JwtException e) {
			throw new GoogleLoginException("ID token rejected: " + e.getMessage(), e);
		}
		String nonce = jwt.getClaimAsString("nonce");
		if (nonce == null || !MessageDigest.isEqual(nonce.getBytes(StandardCharsets.UTF_8),
				expectedNonce.getBytes(StandardCharsets.UTF_8))) {
			throw new GoogleLoginException("ID token nonce mismatch");
		}
		Object verified = jwt.getClaims().get("email_verified");
		if (!(Boolean.TRUE.equals(verified) || "true".equals(verified))) {
			throw new GoogleLoginException("Google email is not verified");
		}
		String subject = jwt.getSubject();
		String email = jwt.getClaimAsString("email");
		if (subject == null || subject.isBlank() || email == null || email.isBlank()) {
			throw new GoogleLoginException("ID token lacks subject or email");
		}
		return new GoogleIdentity(subject, email.trim().toLowerCase(), jwt.getClaimAsString("given_name"),
				jwt.getClaimAsString("family_name"));
	}
}
