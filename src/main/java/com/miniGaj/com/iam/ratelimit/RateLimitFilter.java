package com.miniGaj.com.iam.ratelimit;

import java.io.IOException;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.ratelimit.RateLimiter.Decision;
import com.miniGaj.com.iam.security.SecurityErrorResponder;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * Per-client-IP limits on authentication endpoints, before any work (password
 * hashing, DB lookups, emails) is done. Answers 429 RATE_LIMITED with Retry-After.
 *
 * <p>The client IP is the socket address. Behind a reverse proxy, enable
 * {@code server.forward-headers-strategy} (prod profile) so it is the real client
 * rather than the proxy. Not a Spring bean: registered only in the security chain.
 */
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

	private final RateLimiter rateLimiter;
	private final RateLimitRules rules;
	private final SecurityErrorResponder errorResponder;

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !rules.enabled() || "OPTIONS".equals(request.getMethod());
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Optional<String> rule = rules.ruleForPath(request.getRequestURI().substring(request.getContextPath().length()));
		if (rule.isPresent()) {
			Decision decision = rateLimiter.tryAcquire(rule.get() + ":ip:" + request.getRemoteAddr(),
					rules.get(rule.get()));
			if (!decision.allowed()) {
				long seconds = Math.max(1, (decision.retryAfter().toMillis() + 999) / 1000);
				response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(seconds));
				errorResponder.write(response, ErrorCode.RATE_LIMITED);
				return;
			}
		}
		chain.doFilter(request, response);
	}
}
