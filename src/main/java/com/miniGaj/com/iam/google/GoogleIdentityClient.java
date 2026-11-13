package com.miniGaj.com.iam.google;

/** Talks to Google: turns an authorization code into a verified identity. */
public interface GoogleIdentityClient {

	/**
	 * Exchanges the code (with the PKCE verifier) for tokens and verifies the ID token.
	 *
	 * @throws GoogleLoginException when Google rejects the code or the ID token is not valid
	 */
	GoogleIdentity authenticate(String authorizationCode, String codeVerifier, String expectedNonce);
}
