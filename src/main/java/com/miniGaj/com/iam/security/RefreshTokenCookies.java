package com.miniGaj.com.iam.security;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.dto.AuthTokensResponse;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * Refresh token as an HttpOnly cookie for browser clients: JavaScript cannot read
 * it (XSS cannot steal it), and it is only sent to /api/v1/auth.
 *
 * <p>CSRF: a refresh that relies on the cookie must also carry the
 * {@value #CSRF_HEADER} header. Browsers only let a page add custom headers to
 * cross-origin requests after a CORS preflight, which our strict CORS policy
 * refuses for foreign origins - so another site cannot trigger it. SameSite=Strict
 * adds a second layer. Requests that pass the token in the body are not
 * cookie-authenticated and need no header.
 */
@Component
@RequiredArgsConstructor
public class RefreshTokenCookies {

	public static final String CSRF_HEADER = "X-CSRF-Protection";
	private static final String PATH = "/api/v1/auth";

	private final IamProperties properties;

	/** Sets the cookie and, unless configured otherwise, keeps the token in the body too. */
	public AuthTokensResponse deliver(AuthTokensResponse tokens, HttpServletResponse response) {
		IamProperties.RefreshCookie config = properties.refreshCookie();
		if (!config.enabled()) {
			return tokens;
		}
		response.addHeader(HttpHeaders.SET_COOKIE,
				cookie(tokens.refreshToken(), properties.jwt().refreshTokenTtl().toSeconds()));
		if (config.includeInBody()) {
			return tokens;
		}
		return new AuthTokensResponse(tokens.accessToken(), null, tokens.tokenType(), tokens.expiresIn(),
				tokens.sessionId(), tokens.user());
	}

	public void clear(HttpServletResponse response) {
		if (properties.refreshCookie().enabled()) {
			response.addHeader(HttpHeaders.SET_COOKIE, cookie("", 0));
		}
	}

	/**
	 * The refresh token from the body if given, else from the cookie (which then
	 * requires the CSRF header).
	 *
	 * @throws ApiException REFRESH_TOKEN_INVALID when neither is present, CSRF_HEADER_MISSING
	 */
	public String resolve(String fromBody, HttpServletRequest request) {
		if (fromBody != null && !fromBody.isBlank()) {
			return fromBody;
		}
		String fromCookie = readCookie(request);
		if (fromCookie == null || fromCookie.isBlank()) {
			throw new ApiException(ErrorCode.REFRESH_TOKEN_INVALID);
		}
		String csrf = request.getHeader(CSRF_HEADER);
		if (csrf == null || csrf.isBlank()) {
			throw new ApiException(ErrorCode.CSRF_HEADER_MISSING);
		}
		return fromCookie;
	}

	private String readCookie(HttpServletRequest request) {
		if (!properties.refreshCookie().enabled() || request.getCookies() == null) {
			return null;
		}
		for (Cookie cookie : request.getCookies()) {
			if (properties.refreshCookie().name().equals(cookie.getName())) {
				return cookie.getValue();
			}
		}
		return null;
	}

	private String cookie(String value, long maxAgeSeconds) {
		IamProperties.RefreshCookie config = properties.refreshCookie();
		return ResponseCookie.from(config.name(), value)
				.httpOnly(true)
				.secure(config.secure())
				.sameSite(config.sameSite())
				.path(PATH)
				.maxAge(maxAgeSeconds)
				.build().toString();
	}
}
