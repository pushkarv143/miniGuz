package com.miniGaj.com.care;

import java.util.Map;
import java.util.UUID;

import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.miniGaj.com.care.CareDtos.ActivateRequest;
import com.miniGaj.com.care.CareDtos.CancelRequest;
import com.miniGaj.com.care.CareDtos.ContractRequest;
import com.miniGaj.com.care.CareDtos.ContractView;
import com.miniGaj.com.care.CareDtos.InspectionRequest;
import com.miniGaj.com.files.FileService;
import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.api.PageRequests;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.security.AuthenticatedOnly;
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
@RequestMapping("/api/v1/care/contracts")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Property care", description = "Periodic inspections of land by an assigned field agent")
public class CareController {

	private final CareService careService;

	@Operation(summary = "Request property care", description = "BASIC (quarterly), STANDARD (monthly), PREMIUM (fortnightly).")
	@RequirePermission(PermissionCodes.CARE_REQUEST)
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<ContractView> request(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody ContractRequest request) {
		return ApiResponse.ok("Requested", careService.request(caller, request.plotId(), request.plan()));
	}

	@Operation(summary = "List care contracts", description = "Customers: their own; inspectors: assigned to them. "
			+ "overdue=true lists inspections past due.")
	@RequirePermission(PermissionCodes.CARE_VIEW)
	@GetMapping
	public ApiResponse<PageResponse<ContractView>> list(@RequestParam(required = false) CareContract.Status status,
			@RequestParam(defaultValue = "false") boolean overdue, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(careService.list(status, overdue,
				PageRequests.of(page, size, null, Map.of(), Sort.by(Sort.Direction.ASC, "nextInspectionDue"))));
	}

	@Operation(summary = "Get a care contract", description = "With its inspections.")
	@RequirePermission(PermissionCodes.CARE_VIEW)
	@GetMapping("/{contractId}")
	public ApiResponse<ContractView> get(@PathVariable UUID contractId) {
		return ApiResponse.ok(careService.get(contractId));
	}

	@Operation(summary = "Activate and assign an inspector")
	@RequirePermission(PermissionCodes.CARE_MANAGE)
	@PostMapping("/{contractId}/activate")
	public ApiResponse<ContractView> activate(@PathVariable UUID contractId, @Valid @RequestBody ActivateRequest request) {
		return ApiResponse.ok("Activated", careService.activate(contractId, request.inspectorUserId(), request.startDate()));
	}

	@Operation(summary = "Cancel a care contract", description = "Customers cancel PENDING requests; staff any open one.")
	@AuthenticatedOnly
	@PostMapping("/{contractId}/cancel")
	public ApiResponse<ContractView> cancel(@PathVariable UUID contractId, @Valid @RequestBody CancelRequest request) {
		return ApiResponse.ok("Cancelled", careService.cancel(contractId, request.reason()));
	}

	@Operation(summary = "Record an inspection", description = "multipart: data (JSON) + optional photo (JPEG / PNG / WEBP).")
	@RequirePermission(PermissionCodes.CARE_INSPECT)
	@PostMapping(value = "/{contractId}/inspections", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<ContractView> inspect(@PathVariable UUID contractId, @Valid @RequestPart("data") InspectionRequest data,
			@RequestPart(value = "photo", required = false) MultipartFile photo) {
		return ApiResponse.ok("Inspection recorded", careService.inspect(contractId, data, photo));
	}

	@Operation(summary = "Inspection photo")
	@RequirePermission(PermissionCodes.CARE_VIEW)
	@GetMapping("/{contractId}/inspections/{inspectionId}/photo")
	public ResponseEntity<InputStreamResource> photo(@PathVariable UUID contractId, @PathVariable Long inspectionId) {
		FileService.OpenedFile opened = careService.photo(contractId, inspectionId);
		return ResponseEntity.ok().contentType(MediaType.parseMediaType(opened.file().getContentType()))
				.contentLength(opened.file().getSizeBytes()).header("X-Content-Type-Options", "nosniff")
				.body(new InputStreamResource(opened.content()));
	}
}
