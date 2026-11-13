package com.miniGaj.com.iam.security;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.miniGaj.com.iam.config.IamProperties;

/**
 * Default deny for new code: at startup, every endpoint under {@code /api/v1/}
 * must declare an authorization rule ({@link RequirePermission},
 * {@link AuthenticatedOnly} or {@link PreAuthorize}) on the method or its class.
 * The public/self-service auth endpoints under {@code /api/v1/auth/} are covered
 * by the security filter chain instead.
 */
@Component
public class EndpointAuthorizationVerifier {

	private static final String API_PREFIX = "/api/v1/";
	private static final String AUTH_PREFIX = "/api/v1/auth/";

	private final RequestMappingHandlerMapping handlerMapping;
	private final IamProperties properties;

	public EndpointAuthorizationVerifier(
			@Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping handlerMapping,
			IamProperties properties) {
		this.handlerMapping = handlerMapping;
		this.properties = properties;
	}

	@EventListener(ApplicationStartedEvent.class)
	public void verify() {
		if (!properties.authorization().enforceEndpointRules()) {
			return;
		}
		List<String> unprotected = new ArrayList<>();
		for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
			boolean governed = entry.getKey().getPatternValues().stream()
					.anyMatch(p -> p.startsWith(API_PREFIX) && !p.startsWith(AUTH_PREFIX));
			if (!governed) {
				continue;
			}
			HandlerMethod handler = entry.getValue();
			if (!hasRule(handler)) {
				unprotected.add(entry.getKey() + " -> " + handler.getShortLogMessage() + " (no rule)");
			} else if (!Modifier.isPublic(handler.getMethod().getModifiers())) {
				// Method security proxies only intercept public methods: the rule would be silently ignored.
				unprotected.add(entry.getKey() + " -> " + handler.getShortLogMessage() + " (not public)");
			}
		}
		if (!unprotected.isEmpty()) {
			throw new IllegalStateException("Endpoints without an enforceable authorization rule (add "
					+ "@RequirePermission or @AuthenticatedOnly on a public method): " + unprotected);
		}
	}

	private static boolean hasRule(HandlerMethod method) {
		return AnnotatedElementUtils.hasAnnotation(method.getMethod(), PreAuthorize.class)
				|| AnnotatedElementUtils.hasAnnotation(method.getBeanType(), PreAuthorize.class);
	}
}
