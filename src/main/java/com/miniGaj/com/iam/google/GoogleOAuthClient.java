package com.miniGaj.com.iam.google;

import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.miniGaj.com.iam.config.IamProperties;

/**
 * Real Google client: authorization-code + PKCE exchange at the token endpoint,
 * then ID-token verification. Google's signing keys are fetched lazily from the
 * JWKS endpoint (and cached by Nimbus), so startup never needs network access.
 * Google access/refresh tokens are discarded - we only need the identity.
 */
@Component
public class GoogleOAuthClient implements GoogleIdentityClient {

	private final IamProperties.Google config;
	private final RestClient restClient;
	private final GoogleIdTokenVerifier verifier;

	public GoogleOAuthClient(IamProperties properties) {
		this.config = properties.google();
		this.restClient = RestClient.create();
		this.verifier = new GoogleIdTokenVerifier(
				NimbusJwtDecoder.withJwkSetUri(config.jwkSetUri()).jwsAlgorithm(SignatureAlgorithm.RS256).build(),
				config.clientId() == null ? "" : config.clientId());
	}

	@Override
	public GoogleIdentity authenticate(String authorizationCode, String codeVerifier, String expectedNonce) {
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("grant_type", "authorization_code");
		form.add("code", authorizationCode);
		form.add("code_verifier", codeVerifier);
		form.add("client_id", config.clientId());
		form.add("client_secret", config.clientSecret());
		form.add("redirect_uri", config.redirectUri());

		Map<?, ?> response;
		try {
			response = restClient.post().uri(config.tokenUri())
					.contentType(MediaType.APPLICATION_FORM_URLENCODED)
					.body(form)
					.retrieve()
					.body(Map.class);
		} catch (RestClientException e) {
			throw new GoogleLoginException("Token exchange failed: " + e.getMessage(), e);
		}
		Object idToken = response == null ? null : response.get("id_token");
		if (!(idToken instanceof String token) || token.isBlank()) {
			throw new GoogleLoginException("Token response has no id_token");
		}
		return verifier.verify(token, expectedNonce);
	}
}
