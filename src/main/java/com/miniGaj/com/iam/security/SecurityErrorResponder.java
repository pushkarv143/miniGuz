package com.miniGaj.com.iam.security;

import java.io.IOException;

import org.springframework.http.MediaType;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.exception.ErrorCode;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the standard error envelope for failures raised inside the security
 * filter chain (before any controller runs): 401 when there is no valid
 * authentication, 403 when authenticated but not allowed.
 */
@Component
@RequiredArgsConstructor
public class SecurityErrorResponder {

	private final JsonMapper jsonMapper;

	public AuthenticationEntryPoint authenticationEntryPoint() {
		return (request, response, ex) -> write(response, ErrorCode.UNAUTHENTICATED);
	}

	public AccessDeniedHandler accessDeniedHandler() {
		return (request, response, ex) -> write(response, ErrorCode.ACCESS_DENIED);
	}

	public void write(HttpServletResponse response, ErrorCode code) throws IOException {
		write(response, code, code.getDefaultMessage());
	}

	public void write(HttpServletResponse response, ErrorCode code, String message) throws IOException {
		response.setStatus(code.getStatus().value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		jsonMapper.writeValue(response.getOutputStream(), ApiResponse.error(code.name(), message, null));
	}
}
