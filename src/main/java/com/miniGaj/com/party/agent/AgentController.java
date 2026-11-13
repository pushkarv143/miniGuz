package com.miniGaj.com.party.agent;

import java.util.Map;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.api.PageRequests;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;
import com.miniGaj.com.party.agent.AgentDtos.AgentView;
import com.miniGaj.com.party.agent.AgentDtos.CreateAgentRequest;
import com.miniGaj.com.party.agent.AgentDtos.OnboardCustomerRequest;
import com.miniGaj.com.party.agent.AgentDtos.OnboardedCustomer;
import com.miniGaj.com.party.agent.AgentDtos.RejectAgentRequest;
import com.miniGaj.com.party.agent.AgentDtos.UpdateAgentRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Agents", description = "Agent network: onboarding, approval queue, downline, assisted customer onboarding")
public class AgentController {

	private static final Map<String, String> SORTABLE = Map.of("createdAt", "createdAt", "agentCode", "agentCode",
			"depth", "depth");

	private final AgentService agentService;
	private final CustomerOnboardingService onboardingService;

	@Operation(summary = "Onboard an agent", description = "Agents onboard sub-agents (approval queue); managers and admins "
			+ "with AGENT_APPROVE reaching the new agent onboard directly. The new agent sets a password via the "
			+ "invitation sent on approval.")
	@RequirePermission(PermissionCodes.AGENT_CREATE)
	@PostMapping("/agents")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AgentView> create(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody CreateAgentRequest request) {
		return ApiResponse.ok("Agent onboarded", agentService.create(caller, request));
	}

	@Operation(summary = "List agents", description = "Within the caller's AGENT_VIEW scope (OWN = own downline). "
			+ "status=PENDING_APPROVAL is the approval queue; sponsorUserId lists one agent's direct sub-agents.")
	@RequirePermission(PermissionCodes.AGENT_VIEW)
	@GetMapping("/agents")
	public ApiResponse<PageResponse<AgentView>> list(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@RequestParam(required = false) AgentProfile.Status status,
			@RequestParam(required = false) Long sponsorUserId,
			@RequestParam(required = false) String search,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(required = false) String sort) {
		return ApiResponse.ok(agentService.list(caller, status, sponsorUserId, search,
				PageRequests.of(page, size, sort, SORTABLE, Sort.by(Sort.Direction.ASC, "createdAt"))));
	}

	@Operation(summary = "My agent profile", description = "Agent code, sponsor and downline size of the caller.")
	@RequirePermission(PermissionCodes.AGENT_VIEW)
	@GetMapping("/agents/me")
	public ApiResponse<AgentView> me(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller) {
		return ApiResponse.ok(agentService.me(caller));
	}

	@Operation(summary = "Get an agent")
	@RequirePermission(PermissionCodes.AGENT_VIEW)
	@GetMapping("/agents/{userId}")
	public ApiResponse<AgentView> get(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId) {
		return ApiResponse.ok(agentService.get(caller, userId));
	}

	@Operation(summary = "Approve an agent", description = "Activates the agent and emails the invitation.")
	@RequirePermission(PermissionCodes.AGENT_APPROVE)
	@PostMapping("/agents/{userId}/approve")
	public ApiResponse<AgentView> approve(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId) {
		return ApiResponse.ok("Agent approved", agentService.approve(caller, userId));
	}

	@Operation(summary = "Reject an agent")
	@RequirePermission(PermissionCodes.AGENT_APPROVE)
	@PostMapping("/agents/{userId}/reject")
	public ApiResponse<AgentView> reject(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId, @Valid @RequestBody RejectAgentRequest request) {
		return ApiResponse.ok("Agent rejected", agentService.reject(caller, userId, request.reason()));
	}

	@Operation(summary = "Update an agent", description = "Commission rate, or status ACTIVE / SUSPENDED (suspending signs "
			+ "the agent out everywhere).")
	@RequirePermission(PermissionCodes.AGENT_UPDATE)
	@PatchMapping("/agents/{userId}")
	public ApiResponse<AgentView> update(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId, @Valid @RequestBody UpdateAgentRequest request) {
		return ApiResponse.ok("Agent updated", agentService.update(caller, userId, request));
	}

	@Operation(summary = "Onboard a customer", description = "Assisted / offline onboarding: creates the customer with "
			+ "their mobile number. They sign in with an OTP to that number; the caller is recorded as onboarder.")
	@RequirePermission(PermissionCodes.CUSTOMER_CREATE)
	@PostMapping("/customers")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<OnboardedCustomer> onboardCustomer(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody OnboardCustomerRequest request) {
		return ApiResponse.ok("Customer onboarded", onboardingService.onboard(caller, request));
	}
}
