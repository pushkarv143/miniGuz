package com.miniGaj.com.iam.support;

import com.miniGaj.com.iam.google.GoogleIdentity;
import com.miniGaj.com.iam.google.GoogleIdentityClient;
import com.miniGaj.com.iam.google.GoogleLoginException;

/**
 * Stands in for Google in integration tests: returns the identity the test set up
 * and records what our server sent (code, PKCE verifier, nonce). Real ID-token
 * verification is covered by GoogleIdTokenVerifierTest.
 */
public class FakeGoogleIdentityClient implements GoogleIdentityClient {

	private volatile GoogleIdentity nextIdentity;
	private volatile boolean fail;
	private volatile int calls;
	private volatile String lastCode;
	private volatile String lastCodeVerifier;
	private volatile String lastNonce;

	public void willReturn(GoogleIdentity identity) {
		this.nextIdentity = identity;
		this.fail = false;
	}

	public void willFail() {
		this.fail = true;
	}

	public void reset() {
		nextIdentity = null;
		fail = false;
		calls = 0;
		lastCode = lastCodeVerifier = lastNonce = null;
	}

	@Override
	public GoogleIdentity authenticate(String authorizationCode, String codeVerifier, String expectedNonce) {
		calls++;
		lastCode = authorizationCode;
		lastCodeVerifier = codeVerifier;
		lastNonce = expectedNonce;
		if (fail || nextIdentity == null) {
			throw new GoogleLoginException("Google rejected the code (fake)");
		}
		return nextIdentity;
	}

	public int calls() {
		return calls;
	}

	public String lastCode() {
		return lastCode;
	}

	public String lastCodeVerifier() {
		return lastCodeVerifier;
	}

	public String lastNonce() {
		return lastNonce;
	}
}
