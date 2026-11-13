package com.miniGaj.com.iam.support;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.AuthenticatedOnly;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;
import com.miniGaj.com.iam.security.ResourceRef;

import lombok.RequiredArgsConstructor;

/**
 * Test-only endpoints standing in for business modules (leads, properties,
 * payments) that do not exist yet, so the authorization chain can be tested
 * end to end. Ownership comes from request params here only because there is
 * no real record to load; production code builds {@link ResourceRef} from the
 * record loaded from the database.
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AuthorizationProbeController {

	private final AuthorizationService authorizationService;
	private final ProbePaymentService paymentService;

	@RequirePermission(PermissionCodes.REPORT_VIEW)
	@GetMapping("/test/reports")
	public ApiResponse<Void> reports() {
		return ApiResponse.message("ok");
	}

	@RequirePermission(PermissionCodes.LEAD_DELETE)
	@DeleteMapping("/test/leads/{id}")
	public ApiResponse<Void> deleteLead(@PathVariable long id) {
		return ApiResponse.message("deleted");
	}

	@RequirePermission(PermissionCodes.LEAD_VIEW)
	@GetMapping("/test/lead")
	public ApiResponse<Void> viewLead(@RequestParam(required = false) Long owner, @RequestParam(required = false) Long team,
			@RequestParam(required = false) Long branch) {
		authorizationService.requireAccess(PermissionCodes.LEAD_VIEW, new ResourceRef(owner, team, branch));
		return ApiResponse.message("ok");
	}

	@RequirePermission(PermissionCodes.LEAD_VIEW)
	@GetMapping("/test/leads/scope")
	public ApiResponse<AccessScope> leadListScope() {
		return ApiResponse.ok(authorizationService.listScope(PermissionCodes.LEAD_VIEW));
	}

	@RequirePermission(PermissionCodes.PROPERTY_VIEW)
	@GetMapping("/test/property")
	public ApiResponse<Void> viewProperty(@RequestParam(required = false) Long owner,
			@RequestParam(required = false) Long team, @RequestParam(required = false) Long branch) {
		authorizationService.requireAccess(PermissionCodes.PROPERTY_VIEW, new ResourceRef(owner, team, branch));
		return ApiResponse.message("ok");
	}

	@org.springframework.security.access.prepost.PreAuthorize("@authz.hasAny('REPORT_VIEW', 'REPORT_EXPORT')")
	@GetMapping("/test/any-report")
	public ApiResponse<Void> anyReport() {
		return ApiResponse.message("ok");
	}

	/** Endpoint itself only needs a login; the service method enforces the permission. */
	@AuthenticatedOnly
	@PostMapping("/test/refund")
	public ApiResponse<Map<String, String>> refund() {
		return ApiResponse.ok(Map.of("result", paymentService.refund()));
	}

	@RequirePermission(PermissionCodes.USER_VIEW)
	@GetMapping("/admin/test/ping")
	public ApiResponse<Void> adminPing() {
		return ApiResponse.message("pong");
	}

	@Service
	public static class ProbePaymentService {

		@RequirePermission(PermissionCodes.PAYMENT_REFUND)
		public String refund() {
			return "refunded";
		}
	}
}
