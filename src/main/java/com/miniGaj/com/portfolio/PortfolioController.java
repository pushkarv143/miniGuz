package com.miniGaj.com.portfolio;

import java.util.List;
import java.util.Map;
import java.util.UUID;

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
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;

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
@Tag(name = "Portfolio", description = "What customers own, its value today, and resale")
public class PortfolioController {

	private final PortfolioService portfolioService;

	@Operation(summary = "My portfolio", description = "Registered purchases with purchase price, current value and gain.")
	@RequirePermission(PermissionCodes.PROFILE_VIEW_OWN)
	@GetMapping("/me/portfolio")
	public ApiResponse<PortfolioService.Portfolio> mine(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller) {
		return ApiResponse.ok(portfolioService.mine(caller.userId()));
	}

	@Operation(summary = "Ask to resell a unit I own")
	@RequirePermission(PermissionCodes.PROFILE_UPDATE_OWN)
	@PostMapping("/me/portfolio/{bookingId}/resale")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PortfolioService.ResaleView> resale(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller, @PathVariable UUID bookingId, @Valid @RequestBody PortfolioService.ResaleRequestBody body) {
		return ApiResponse.ok("Request received", portfolioService.requestResale(caller.userId(), bookingId, body));
	}

	@Operation(summary = "Record a plot valuation")
	@RequirePermission(PermissionCodes.PORTFOLIO_VALUE)
	@PostMapping("/portfolio/valuations")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PlotValuation> value(@Valid @RequestBody PortfolioService.ValuationRequest request) {
		return ApiResponse.ok(portfolioService.recordValuation(request));
	}

	@Operation(summary = "Valuation history of a plot")
	@RequirePermission(PermissionCodes.PORTFOLIO_VALUE)
	@GetMapping("/portfolio/valuations")
	public ApiResponse<List<PlotValuation>> valuations(@RequestParam UUID plotId) {
		return ApiResponse.ok(portfolioService.valuations(plotId));
	}

	@Operation(summary = "Open resale requests")
	@RequirePermission(PermissionCodes.PORTFOLIO_VALUE)
	@GetMapping("/portfolio/resale-requests")
	public ApiResponse<List<PortfolioService.ResaleView>> resales() {
		return ApiResponse.ok(portfolioService.openResales());
	}

	@Operation(summary = "Update a resale request", description = "status: IN_PROGRESS or CLOSED")
	@RequirePermission(PermissionCodes.PORTFOLIO_VALUE)
	@PatchMapping("/portfolio/resale-requests/{id}")
	public ApiResponse<PortfolioService.ResaleView> updateResale(@PathVariable Long id,
			@RequestBody Map<String, String> body) {
		return ApiResponse.ok(portfolioService.updateResale(id, ResaleRequest.Status.valueOf(body.get("status"))));
	}
}
