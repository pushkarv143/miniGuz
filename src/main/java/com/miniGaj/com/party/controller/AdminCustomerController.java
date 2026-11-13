package com.miniGaj.com.party.controller;

import java.util.Map;

import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.api.PageRequests;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;
import com.miniGaj.com.party.dto.PartyDtos.CustomerDetailsResponse;
import com.miniGaj.com.party.dto.PartyDtos.CustomerSummary;
import com.miniGaj.com.party.service.CustomerDirectoryService;
import com.miniGaj.com.party.service.CustomerProfileService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/admin/customers")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin - Customers", description = "Customer profiles for back-office staff")
public class AdminCustomerController {

	private final CustomerProfileService profileService;
	private final CustomerDirectoryService directoryService;

	@Operation(summary = "Search customers", description = "By name, email or phone digits; newest first. Same reach as "
			+ "the details endpoint.")
	@RequirePermission(PermissionCodes.CUSTOMER_VIEW)
	@GetMapping
	public ApiResponse<PageResponse<CustomerSummary>> customers(@RequestParam(required = false) String search,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(directoryService.search(search,
				PageRequests.of(page, size, null, Map.of(), Sort.by(Sort.Direction.DESC, "createdAt"))));
	}

	@Operation(summary = "Customer details", description = "Profile, addresses and consents. CUSTOMER_VIEW scope: OWN = "
			+ "customers you onboarded, TEAM / BRANCH = onboarded by your team / branch, ALL = every customer.")
	@RequirePermission(PermissionCodes.CUSTOMER_VIEW)
	@GetMapping("/{userId}")
	public ApiResponse<CustomerDetailsResponse> customer(@PathVariable Long userId) {
		return ApiResponse.ok(profileService.customerDetails(userId));
	}
}
