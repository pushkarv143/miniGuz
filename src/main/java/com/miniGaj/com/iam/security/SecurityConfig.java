package com.miniGaj.com.iam.security;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.controller.AccountRecoveryController;
import com.miniGaj.com.common.web.RequestIdFilter;
import com.miniGaj.com.iam.controller.AuthController;
import com.miniGaj.com.iam.controller.PhoneAuthController;
import com.miniGaj.com.iam.controller.RetiredEndpointsController;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.google.GoogleAuthController;
import com.miniGaj.com.iam.ratelimit.RateLimitFilter;
import com.miniGaj.com.iam.ratelimit.RateLimitRules;
import com.miniGaj.com.iam.ratelimit.RateLimiter;

import lombok.RequiredArgsConstructor;

/**
 * Central HTTP security. Stateless: every request is authenticated from its
 * bearer token by {@link JwtAuthenticationFilter}; nothing is kept in an HTTP session.
 */
@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

	/** Lets {@link RequirePermission} fill its value into the @PreAuthorize template. */
	@Bean
	static AnnotationTemplateExpressionDefaults annotationTemplateExpressionDefaults() {
		return new AnnotationTemplateExpressionDefaults();
	}

	/** Coarse gate in front of the permission checks: admin APIs are for employees only. */
	private static AuthorizationDecision backOfficeOnly(Supplier<? extends Authentication> authentication) {
		Authentication auth = authentication.get();
		boolean backOffice = auth != null && auth.getPrincipal() instanceof AuthenticatedUser user
				&& user.userType() == UserType.BACK_OFFICE;
		return new AuthorizationDecision(backOffice);
	}

	private static final String[] API_DOCS = { "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html" };

	private static final String[] OPS_ENDPOINTS = { "/actuator/health", "/actuator/health/**", "/actuator/info",
			"/actuator/prometheus" };

	/** API responses are data, never pages: nothing may be loaded, framed or embedded from them. */
	private static final String API_CSP = "default-src 'none'; frame-ancestors 'none'; base-uri 'none'";

	private final IamProperties properties;
	private final SecurityErrorResponder errorResponder;
	private final JwtService jwtService;
	private final AuthenticationContextService authenticationContextService;
	private final RateLimiter rateLimiter;
	private final RateLimitRules rateLimitRules;
	private final ObjectProvider<PublicReadPaths> publicReadPaths;
	private final ObjectProvider<PublicWritePaths> publicWritePaths;

	/**
	 * Strict CORS: only the configured frontends, never "*". Credentials are allowed
	 * because the refresh token travels in a cookie.
	 */
	@Bean
	public CorsConfigurationSource corsConfigurationSource() {
		List<String> origins = new ArrayList<>(List.of(properties.links().frontendUrl(),
				properties.links().adminFrontendUrl()));
		if (properties.cors().extraAllowedOrigins() != null) {
			origins.addAll(properties.cors().extraAllowedOrigins());
		}
		origins.removeIf(origin -> origin == null || origin.isBlank());
		CorsConfiguration config = new CorsConfiguration();
		// Frontend URLs may carry a path (e.g. http://localhost:3000/admin); an origin never does.
		config.setAllowedOrigins(origins.stream().map(SecurityConfig::originOf).distinct().toList());
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		config.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE,
				RefreshTokenCookies.CSRF_HEADER));
		config.setExposedHeaders(List.of(HttpHeaders.RETRY_AFTER, RequestIdFilter.HEADER));
		config.setAllowCredentials(true);
		config.setMaxAge(3600L);
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", config);
		return source;
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		String[] retiredPaths = RetiredEndpointsController.PATHS.toArray(String[]::new);
		Set<String> publicAuthPathSet = new HashSet<>(AuthController.PUBLIC_PATHS);
		publicAuthPathSet.addAll(AccountRecoveryController.PUBLIC_PATHS);
		publicAuthPathSet.addAll(PhoneAuthController.PUBLIC_PATHS);
		publicAuthPathSet.add(GoogleAuthController.EXCHANGE);
		publicWritePaths.orderedStream().forEach(p -> publicAuthPathSet.addAll(p.paths()));
		String[] publicAuthPaths = publicAuthPathSet.toArray(String[]::new);
		Set<String> publicGetPathSet = new HashSet<>(GoogleAuthController.PUBLIC_GET_PATHS);
		publicReadPaths.orderedStream().forEach(p -> publicGetPathSet.addAll(p.paths()));
		String[] publicGetPaths = publicGetPathSet.toArray(String[]::new);
		Set<String> unauthenticatedPaths = new HashSet<>(publicAuthPathSet);
		unauthenticatedPaths.addAll(GoogleAuthController.PUBLIC_GET_PATHS);

		http
				// Token-based CSRF is not needed: every authenticated request carries a Bearer header,
				// which browsers never attach on their own. The one cookie (refresh token) is protected
				// by SameSite + the custom X-CSRF-Protection header check in RefreshTokenCookies.
				.csrf(AbstractHttpConfigurer::disable)
				.cors(Customizer.withDefaults())
				.headers(h -> h
						.referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
						.addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
								PathPatternRequestMatcher.withDefaults().matcher("/api/**"),
								new StaticHeadersWriter("Content-Security-Policy", API_CSP))))
				.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.httpBasic(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.logout(AbstractHttpConfigurer::disable)
				// Rate limiting first, so throttled requests cost nothing (no token parsing, no DB).
				.addFilterBefore(new RateLimitFilter(rateLimiter, rateLimitRules, errorResponder),
						UsernamePasswordAuthenticationFilter.class)
				.addFilterAfter(new JwtAuthenticationFilter(jwtService, authenticationContextService, errorResponder,
						Set.copyOf(unauthenticatedPaths)), RateLimitFilter.class)
				.exceptionHandling(e -> e
						.authenticationEntryPoint(errorResponder.authenticationEntryPoint())
						.accessDeniedHandler(errorResponder.accessDeniedHandler()))
				.authorizeHttpRequests(auth -> auth
						.requestMatchers(API_DOCS).permitAll()
						// Probes and metrics; in production on the internal management port only.
						.requestMatchers(OPS_ENDPOINTS).permitAll()
						.requestMatchers("/error").permitAll()
						.requestMatchers(HttpMethod.POST, publicAuthPaths).permitAll()
						.requestMatchers(HttpMethod.GET, publicGetPaths).permitAll()
						.requestMatchers("/api/v1/admin/**").access((authentication, context) -> backOfficeOnly(authentication))
						// Retired pre-IAM endpoints: open only so every caller gets the 410 + replacement.
						.requestMatchers(retiredPaths).permitAll()
						// Default deny: everything else needs an authenticated user.
						.anyRequest().authenticated());

		return http.build();
	}

	/** scheme://host[:port] of a URL. */
	static String originOf(String url) {
		java.net.URI uri = java.net.URI.create(url.trim());
		if (uri.getScheme() == null || uri.getHost() == null) {
			throw new IllegalStateException("Not an absolute URL for CORS: " + url);
		}
		return uri.getScheme() + "://" + uri.getHost() + (uri.getPort() == -1 ? "" : ":" + uri.getPort());
	}
}
