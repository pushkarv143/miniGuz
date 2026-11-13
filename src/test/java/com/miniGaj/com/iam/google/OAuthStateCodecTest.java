package com.miniGaj.com.iam.google;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.miniGaj.com.iam.google.OAuthStateCodec.OAuthState;
import com.miniGaj.com.iam.support.TestProperties;

class OAuthStateCodecTest {

	private final OAuthStateCodec codec = new OAuthStateCodec(TestProperties.defaults());
	private final Instant now = Instant.parse("2026-10-20T12:00:00Z");

	@Test
	void roundTripsAndRejectsTamperingAndExpiry() {
		OAuthState state = codec.newState(now.plusSeconds(600));
		String cookie = codec.encode(state);

		assertThat(codec.decode(cookie, now)).contains(state);
		assertThat(codec.decode(cookie, now.plusSeconds(601))).isEmpty();

		String[] parts = cookie.split("\\.");
		String swappedNonce = String.join(".", parts[0], "attacker-nonce", parts[2], parts[3], parts[4]);
		assertThat(codec.decode(swappedNonce, now)).isEmpty();
		String extended = String.join(".", parts[0], parts[1], parts[2], String.valueOf(now.plusSeconds(99999).getEpochSecond()), parts[4]);
		assertThat(codec.decode(extended, now)).isEmpty();
		assertThat(codec.decode("garbage", now)).isEmpty();
		assertThat(codec.decode(null, now)).isEmpty();
	}

	@Test
	void pkceChallengeMatchesRfc7636Example() {
		assertThat(OAuthStateCodec.codeChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
				.isEqualTo("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
	}
}
