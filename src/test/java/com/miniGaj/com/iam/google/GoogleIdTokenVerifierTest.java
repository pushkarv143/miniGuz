package com.miniGaj.com.iam.google;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

/** OIDC ID-token checks, using locally signed tokens in place of Google's keys. */
class GoogleIdTokenVerifierTest {

	private static final String CLIENT_ID = "test-client-id";
	private static final String NONCE = "expected-nonce";

	private final KeyPair googleKey = rsa();
	private final KeyPair attackerKey = rsa();
	private final GoogleIdTokenVerifier verifier = new GoogleIdTokenVerifier(
			NimbusJwtDecoder.withPublicKey((RSAPublicKey) googleKey.getPublic()).build(), CLIENT_ID);

	@Test
	void acceptsAValidGoogleIdToken() {
		GoogleIdentity identity = verifier.verify(token(googleKey, c -> { }), NONCE);
		assertThat(identity).isEqualTo(new GoogleIdentity("google-sub-123", "john@gmail.com", "John", "Doe"));
	}

	@Test
	void rejectsForgedOrMisdirectedTokens() {
		assertRejected(token(attackerKey, c -> { }), NONCE);                                 // not signed by Google
		assertRejected(token(googleKey, c -> c.audience(List.of("someone-elses-app"))), NONCE); // wrong audience
		assertRejected(token(googleKey, c -> c.issuer("https://evil.example.com")), NONCE);  // wrong issuer
		assertRejected(token(googleKey, c -> c.issuedAt(Instant.now().minusSeconds(7200))
				.expiresAt(Instant.now().minusSeconds(3600))), NONCE);                       // expired
		assertRejected(token(googleKey, c -> { }), "another-nonce");                         // replayed / foreign nonce
		assertRejected(token(googleKey, c -> c.claim("email_verified", false)), NONCE);      // unverified email
	}

	private void assertRejected(String idToken, String nonce) {
		assertThatThrownBy(() -> verifier.verify(idToken, nonce)).isInstanceOf(GoogleLoginException.class);
	}

	private static String token(KeyPair key, Consumer<JwtClaimsSet.Builder> customize) {
		RSAKey jwk = new RSAKey.Builder((RSAPublicKey) key.getPublic()).privateKey((RSAPrivateKey) key.getPrivate())
				.keyID("k1").build();
		NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)));
		Instant now = Instant.now();
		JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
				.issuer("https://accounts.google.com")
				.audience(List.of(CLIENT_ID))
				.subject("google-sub-123")
				.issuedAt(now)
				.expiresAt(now.plusSeconds(3600))
				.claim("nonce", NONCE)
				.claim("email", "John@Gmail.com")
				.claim("email_verified", true)
				.claim("given_name", "John")
				.claim("family_name", "Doe");
		customize.accept(claims);
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).keyId("k1").build(),
				claims.build())).getTokenValue();
	}

	private static KeyPair rsa() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			return generator.generateKeyPair();
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}
}
