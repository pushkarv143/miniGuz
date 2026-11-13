package com.miniGaj.com.iam.google;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.security.SecureTokens;

/**
 * The OAuth "state" of one sign-in attempt, kept in a short-lived HttpOnly cookie
 * instead of server memory (works across instances). The value is HMAC-signed so
 * it cannot be forged or altered; it only ever travels between our server and the
 * same browser.
 *
 * <p>Format: {@code state.nonce.codeVerifier.expiresAtEpochSeconds.signature},
 * all parts base64url (no dots).
 */
@Component
public class OAuthStateCodec {

	public record OAuthState(String state, String nonce, String codeVerifier, Instant expiresAt) {
	}

	private static final String HMAC = "HmacSHA256";
	private final byte[] key;

	public OAuthStateCodec(IamProperties properties) {
		// Derived from, but distinct from, the JWT signing key.
		this.key = hmac(Base64.getDecoder().decode(properties.jwt().secret().trim()),
				"oauth-state-cookie-v1".getBytes(StandardCharsets.UTF_8));
	}

	public OAuthState newState(Instant expiresAt) {
		return new OAuthState(SecureTokens.newToken(), SecureTokens.newToken(), SecureTokens.newToken(), expiresAt);
	}

	public String encode(OAuthState s) {
		String payload = s.state() + "." + s.nonce() + "." + s.codeVerifier() + "." + s.expiresAt().getEpochSecond();
		return payload + "." + sign(payload);
	}

	/** Empty when missing, malformed, tampered with or expired. */
	public Optional<OAuthState> decode(String value, Instant now) {
		if (value == null) {
			return Optional.empty();
		}
		String[] parts = value.split("\\.");
		if (parts.length != 5) {
			return Optional.empty();
		}
		String payload = String.join(".", parts[0], parts[1], parts[2], parts[3]);
		if (!MessageDigest.isEqual(sign(payload).getBytes(StandardCharsets.US_ASCII),
				parts[4].getBytes(StandardCharsets.US_ASCII))) {
			return Optional.empty();
		}
		Instant expiresAt;
		try {
			expiresAt = Instant.ofEpochSecond(Long.parseLong(parts[3]));
		} catch (NumberFormatException e) {
			return Optional.empty();
		}
		if (!expiresAt.isAfter(now)) {
			return Optional.empty();
		}
		return Optional.of(new OAuthState(parts[0], parts[1], parts[2], expiresAt));
	}

	/** PKCE S256 challenge for a verifier. */
	public static String codeChallenge(String codeVerifier) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private String sign(String payload) {
		return Base64.getUrlEncoder().withoutPadding()
				.encodeToString(hmac(key, payload.getBytes(StandardCharsets.UTF_8)));
	}

	private static byte[] hmac(byte[] key, byte[] data) {
		try {
			Mac mac = Mac.getInstance(HMAC);
			mac.init(new SecretKeySpec(key, HMAC));
			return mac.doFinal(data);
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
