package com.miniGaj.com.iam.service;

import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;

/**
 * IP and user agent of the current HTTP request, or empty values outside a request.
 * Uses the socket address only; X-Forwarded-For is honoured once a trusted proxy
 * is configured (server.forward-headers-strategy, phase 7).
 */
public record ClientInfo(String ipAddress, String userAgent) {

	private static final int MAX_USER_AGENT = 512;
	private static final ClientInfo NONE = new ClientInfo(null, null);

	public static ClientInfo current() {
		if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
			return NONE;
		}
		return from(attributes.getRequest());
	}

	public static ClientInfo from(HttpServletRequest request) {
		String userAgent = request.getHeader("User-Agent");
		if (userAgent != null && userAgent.length() > MAX_USER_AGENT) {
			userAgent = userAgent.substring(0, MAX_USER_AGENT);
		}
		return new ClientInfo(request.getRemoteAddr(), userAgent);
	}
}
