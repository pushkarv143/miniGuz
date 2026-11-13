package com.miniGaj.com.iam.admin.controller;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.admin.dto.DirectoryDtos.PersonName;
import com.miniGaj.com.iam.admin.dto.DirectoryDtos.StaffMember;
import com.miniGaj.com.iam.admin.service.DirectoryService;
import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.security.AuthenticatedOnly;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/admin/directory")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin: directory", description = "Names behind user ids, and staff pickers for the office screens")
public class AdminDirectoryController {

	private final DirectoryService directoryService;

	@Operation(summary = "Names of users", description = "Employees always; customers only for staff who already see "
			+ "customer-linked records (leads, bookings, payments, plots under review, care). Unknown ids are left out.")
	@AuthenticatedOnly
	@GetMapping("/names")
	public ApiResponse<List<PersonName>> names(@RequestParam List<Long> ids) {
		return ApiResponse.ok(directoryService.names(ids));
	}

	@Operation(summary = "Staff picker", description = "Active employees (max 50), optionally only those holding a "
			+ "permission, e.g. permission=CARE_INSPECT for inspectors or LEAD_VIEW for lead owners.")
	@PreAuthorize("@authz.hasAny('LEAD_ASSIGN', 'CARE_MANAGE', 'AGENT_VIEW', 'USER_VIEW')")
	@GetMapping("/staff")
	public ApiResponse<List<StaffMember>> staff(@RequestParam(required = false) String search,
			@RequestParam(required = false) String permission) {
		return ApiResponse.ok(directoryService.staff(search, permission));
	}
}
