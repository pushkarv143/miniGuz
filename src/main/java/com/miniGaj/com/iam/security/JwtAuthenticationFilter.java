package com.miniGaj.com.iam.security;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * Authenticates requests carrying {@code Authorization: Bearer <access token>}.
 * <ul>
 * <li>No header: continues anonymously; protected endpoints then answer 401.</li>
 * <li>Bad/expired token, revoked session: 401 immediately (never silently anonymous).</li>
 * <li>Inactive/locked account: 403.</li>
 * <li>Password change pending: 403 except on the endpoints needed to change it.</li>
 * </ul>
 * Not a Spring bean on purpose, so it is only registered in the security chain.
 */
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

	private static final String BEARER = "Bearer ";

	/** Reachable while a forced password change is pending. */
	private static final Set<String> FORCED_CHANGE_ALLOWED = Set.of(
			"/api/v1/auth/me",
			"/api/v1/auth/password/change",
			"/api/v1/auth/logout",
			"/api/v1/auth/logout-all",
			"/api/v1/auth/sessions");

	private final JwtService jwtService;
	private final AuthenticationContextService authenticationContextService;
	private final SecurityErrorResponder errorResponder;
	/** Exact paths (login, register, refresh) where a stale token must not block the request. */
	private final Set<String> publicPaths;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		String path = pathOf(request);
		if (header == null || !header.startsWith(BEARER) || publicPaths.contains(path)) {
			chain.doFilter(request, response);
			return;
		}

		AuthenticatedUser user;
		try {
			JwtService.AccessTokenClaims claims = jwtService.verify(header.substring(BEARER.length()).trim());
			user = authenticationContextService.authenticate(claims);
		} catch (ApiException e) {
			SecurityContextHolder.clearContext();
			errorResponder.write(response, e.getErrorCode());
			return;
		}

		if (user.forcePasswordChange() && !isAllowedDuringForcedChange(path)) {
			errorResponder.write(response, ErrorCode.PASSWORD_CHANGE_REQUIRED);
			return;
		}

		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
		SecurityContextHolder.setContext(context);
		chain.doFilter(request, response);
	}

	private static boolean isAllowedDuringForcedChange(String path) {
		return FORCED_CHANGE_ALLOWED.contains(path) || path.startsWith("/api/v1/auth/sessions/");
	}

	private static String pathOf(HttpServletRequest request) {
		return request.getRequestURI().substring(request.getContextPath().length());
	}
}
