package com.miniGaj.com.iam.google;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.controller.AuthController;
import com.miniGaj.com.iam.dto.AuthTokensResponse;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.google.OAuthStateCodec.OAuthState;
import com.miniGaj.com.iam.security.RefreshTokenCookies;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Google sign-in for customers (authorization code flow + PKCE, OpenID Connect).
 * <pre>
 * browser -> GET  /google            302 to Google, sets signed state cookie
 * Google  -> GET  /google/callback   checks state, verifies ID token,
 *                                    302 to FRONTEND_URL/auth/google#code=...
 * SPA     -> POST /google/exchange   code -> access + refresh tokens
 * </pre>
 * Tokens never appear in a URL; the one-time code sits in the fragment, which
 * browsers do not send to servers or in Referer headers.
 */
@Slf4j
@RestController
@RequestMapping(AuthController.BASE_PATH + "/google")
@RequiredArgsConstructor
@Tag(name = "Google sign-in", description = "Customer sign-in / sign-up with Google")
public class GoogleAuthController {

	public static final String START = AuthController.BASE_PATH + "/google";
	public static final String CALLBACK = START + "/callback";
	public static final String EXCHANGE = START + "/exchange";
	/** Browser-navigation endpoints (GET). */
	public static final List<String> PUBLIC_GET_PATHS = List.of(START, CALLBACK);

	static final String STATE_COOKIE = "mg_google_state";

	private final GoogleIdentityClient googleClient;
	private final GoogleLoginService googleLoginService;
	private final OAuthStateCodec stateCodec;
	private final RefreshTokenCookies refreshCookies;
	private final IamProperties properties;
	private final Clock clock;

	public record ExchangeRequest(
			@Schema(description = "The #code=... value from the frontend redirect") @NotBlank @Size(max = 256) String code,
			@Size(max = 128) String deviceId,
			@Size(max = 255) String deviceName) {
	}

	@Operation(summary = "Start Google sign-in", description = "Open in the browser (not via XHR). Redirects to Google.")
	@GetMapping
	public void start(HttpServletResponse response) throws IOException {
		IamProperties.Google google = requireEnabled();
		OAuthState state = stateCodec.newState(clock.instant().plus(google.stateTtl()));
		response.addHeader(HttpHeaders.SET_COOKIE, stateCookie(stateCodec.encode(state), google.stateTtl().toSeconds()));
		response.sendRedirect(UriComponentsBuilder.fromUriString(google.authorizationUri())
				.queryParam("client_id", google.clientId())
				.queryParam("redirect_uri", google.redirectUri())
				.queryParam("response_type", "code")
				.queryParam("scope", "openid email profile")
				.queryParam("state", state.state())
				.queryParam("nonce", state.nonce())
				.queryParam("code_challenge", OAuthStateCodec.codeChallenge(state.codeVerifier()))
				.queryParam("code_challenge_method", "S256")
				.queryParam("prompt", "select_account")
				.encode().build().toUriString());
	}

	@Operation(summary = "Google redirect target", description = "Called by Google, never directly. Redirects to the frontend.")
	@GetMapping("/callback")
	public void callback(@RequestParam(required = false) String code, @RequestParam(required = false) String state,
			@RequestParam(required = false) String error,
			@CookieValue(name = STATE_COOKIE, required = false) String stateCookie,
			HttpServletResponse response) throws IOException {
		requireEnabled();
		response.addHeader(HttpHeaders.SET_COOKIE, stateCookie("", 0)); // single use, always cleared

		if (error != null) {
			redirectToFrontend(response, "error", "GOOGLE_LOGIN_CANCELLED");
			return;
		}
		Optional<OAuthState> expected = stateCodec.decode(stateCookie, clock.instant());
		if (code == null || state == null || expected.isEmpty() || !MessageDigest.isEqual(
				state.getBytes(StandardCharsets.UTF_8), expected.get().state().getBytes(StandardCharsets.UTF_8))) {
			redirectToFrontend(response, "error", ErrorCode.OAUTH_STATE_INVALID.name());
			return;
		}
		try {
			GoogleIdentity identity = googleClient.authenticate(code, expected.get().codeVerifier(),
					expected.get().nonce());
			redirectToFrontend(response, "code", googleLoginService.signIn(identity));
		} catch (GoogleLoginException e) {
			log.warn("Google sign-in failed: {}", e.getMessage());
			redirectToFrontend(response, "error", ErrorCode.GOOGLE_LOGIN_FAILED.name());
		} catch (ApiException e) {
			redirectToFrontend(response, "error", e.getErrorCode().name());
		}
	}

	@Operation(summary = "Exchange the one-time code for tokens", description = "Single use, valid for 60 seconds.")
	@PostMapping("/exchange")
	public ApiResponse<AuthTokensResponse> exchange(@Valid @RequestBody ExchangeRequest request,
			HttpServletResponse response) {
		requireEnabled();
		return ApiResponse.ok(refreshCookies.deliver(
				googleLoginService.exchange(request.code(), request.deviceId(), request.deviceName()), response));
	}

	private IamProperties.Google requireEnabled() {
		IamProperties.Google google = properties.google();
		if (!google.enabled()) {
			throw new ApiException(ErrorCode.FEATURE_UNAVAILABLE,
					"Google sign-in is not configured (set GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, GOOGLE_REDIRECT_URI)");
		}
		return google;
	}

	private String stateCookie(String value, long maxAgeSeconds) {
		return ResponseCookie.from(STATE_COOKIE, value)
				.httpOnly(true)
				.secure(properties.google().cookieSecure())
				// Lax: sent on the top-level redirect back from Google, not on cross-site sub-requests.
				.sameSite("Lax")
				.path(START)
				.maxAge(maxAgeSeconds)
				.build().toString();
	}

	private void redirectToFrontend(HttpServletResponse response, String key, String value) throws IOException {
		String base = properties.links().frontendUrl();
		base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
		response.sendRedirect(base + "/auth/google#" + key + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8));
	}
}
