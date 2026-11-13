package com.miniGaj.com.iam.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.exception.ErrorCode;

import io.swagger.v3.oas.annotations.Hidden;

/**
 * The pre-IAM endpoints (plaintext PIN/OTP auth, unauthenticated agent and plot
 * APIs). They answer 410 Gone with the replacement, for any method, so old
 * clients fail loudly instead of with a confusing 401/404.
 */
@Hidden
@RestController
public class RetiredEndpointsController {

	static final String LEGACY_AUTH = "/authanticate/v1/**";
	static final String LEGACY_USERS = "/user/v1/**";
	static final String LEGACY_PLOTS = "/plot/v1/**";

	/** Reachable without a token: the answer is the same for everyone. */
	public static final List<String> PATHS = List.of(LEGACY_AUTH, LEGACY_USERS, LEGACY_PLOTS);

	@RequestMapping(LEGACY_AUTH)
	public ResponseEntity<ApiResponse<Void>> legacyAuth() {
		return gone("Use /api/v1/auth: customer/register, login, backoffice/login, email/verify, password/forgot");
	}

	@RequestMapping(LEGACY_USERS)
	public ResponseEntity<ApiResponse<Void>> legacyUsers() {
		return gone("Agents: /api/v1/agents (onboard, approve, downline); assisted customer onboarding: POST /api/v1/customers");
	}

	@RequestMapping(LEGACY_PLOTS)
	public ResponseEntity<ApiResponse<Void>> legacyPlots() {
		return gone("Use /api/v1/plots (signed in): POST /api/v1/plots, POST /api/v1/plots/on-behalf/{ownerUserId}, "
				+ "POST /api/v1/plots/{plotId}/documents, POST /api/v1/plots/{plotId}/media, POST /api/v1/plots/{plotId}/submit");
	}

	private static ResponseEntity<ApiResponse<Void>> gone(String replacement) {
		ErrorCode code = ErrorCode.ENDPOINT_RETIRED;
		return ResponseEntity.status(code.getStatus())
				.body(ApiResponse.error(code.name(), code.getDefaultMessage(), Map.of("replacement", replacement)));
	}
}
