package com.miniGaj.com.listing.web;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Sort;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.common.Enum.PlotType;
import com.miniGaj.com.files.FileService;
import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.api.PageRequests;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;
import com.miniGaj.com.listing.domain.Inquiry;
import com.miniGaj.com.listing.domain.Listing;
import com.miniGaj.com.listing.service.EngagementService;
import com.miniGaj.com.listing.service.ListingSearchService;
import com.miniGaj.com.listing.service.ListingService;
import com.miniGaj.com.listing.web.ListingDtos.CreateListingRequest;
import com.miniGaj.com.listing.web.ListingDtos.InquiryRequest;
import com.miniGaj.com.listing.web.ListingDtos.InquiryUpdateRequest;
import com.miniGaj.com.listing.web.ListingDtos.InquiryView;
import com.miniGaj.com.listing.web.ListingDtos.ListingView;
import com.miniGaj.com.listing.web.ListingDtos.ManagedListingView;
import com.miniGaj.com.listing.web.ListingDtos.UnitPriceRequest;
import com.miniGaj.com.listing.web.ListingDtos.UnitView;
import com.miniGaj.com.listing.web.ListingDtos.WalkInLeadRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Listings", description = "Public search, listing management, favorites and inquiries")
public class ListingController {

	/** Readable without signing in (see SecurityConfig). */
	public static final List<String> PUBLIC_GET_PATHS = List.of("/api/v1/listings", "/api/v1/listings/*",
			"/api/v1/listings/*/media/*");

	private final ListingSearchService searchService;
	private final ListingService listingService;
	private final EngagementService engagementService;

	// --- Public -------------------------------------------------------------

	@Operation(summary = "Search listings", description = "Public. q = words (title, description, village, district, "
			+ "state); lat + lng + radiusKm = map search. sort: newest, price_asc, price_desc, area_desc, distance, relevance.")
	@PreAuthorize("permitAll()")
	@GetMapping("/listings")
	public ApiResponse<PageResponse<ListingView>> search(@RequestParam(required = false) String q,
			@RequestParam(required = false) PlotType plotType, @RequestParam(required = false) String state,
			@RequestParam(required = false) String district, @RequestParam(required = false) BigDecimal minPrice,
			@RequestParam(required = false) BigDecimal maxPrice, @RequestParam(required = false) BigDecimal minAreaSqM,
			@RequestParam(required = false) BigDecimal maxAreaSqM, @RequestParam(required = false) BigDecimal lat,
			@RequestParam(required = false) BigDecimal lng, @RequestParam(required = false) Double radiusKm,
			@RequestParam(required = false) Listing.SaleMode saleMode, @RequestParam(required = false) String sort,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(searchService.search(new ListingSearchService.Criteria(q, plotType, state, district,
				minPrice, maxPrice, minAreaSqM, maxAreaSqM, lat, lng, radiusKm, saleMode, sort), page, size));
	}

	@Operation(summary = "Get a listing", description = "Public; units with their availability.")
	@PreAuthorize("permitAll()")
	@GetMapping("/listings/{listingId}")
	public ApiResponse<ListingView> get(@PathVariable UUID listingId) {
		return ApiResponse.ok(searchService.get(listingId));
	}

	@Operation(summary = "Listing photo / video", description = "Public, for published listings only.")
	@PreAuthorize("permitAll()")
	@GetMapping("/listings/{listingId}/media/{mediaId}")
	public ResponseEntity<InputStreamResource> media(@PathVariable UUID listingId, @PathVariable Long mediaId) {
		FileService.OpenedFile opened = searchService.media(listingId, mediaId);
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(opened.file().getContentType()))
				.contentLength(opened.file().getSizeBytes())
				.cacheControl(CacheControl.maxAge(java.time.Duration.ofHours(1)).cachePublic())
				.header("X-Content-Type-Options", "nosniff")
				.body(new InputStreamResource(opened.content()));
	}

	// --- Staff: listing management ------------------------------------------

	@Operation(summary = "Create a listing", description = "From a VERIFIED plot; WHOLE (price) or SHARED (units). "
			+ "Status DRAFT until published.")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@PostMapping("/listings")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<ManagedListingView> create(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody CreateListingRequest request) {
		return ApiResponse.ok("Listing created", listingService.create(caller, request));
	}

	@Operation(summary = "Listings I manage", description = "Any status, within PROPERTY_APPROVE reach.")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@GetMapping("/listings/manage")
	public ApiResponse<PageResponse<ManagedListingView>> manage(@RequestParam(required = false) Listing.Status status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(listingService.listManaged(status,
				PageRequests.of(page, size, null, Map.of(), Sort.by(Sort.Direction.DESC, "createdAt"))));
	}

	@Operation(summary = "A listing I manage")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@GetMapping("/listings/manage/{listingId}")
	public ApiResponse<ManagedListingView> managed(@PathVariable UUID listingId) {
		return ApiResponse.ok(listingService.getManaged(listingId));
	}

	@Operation(summary = "Publish a listing", description = "DRAFT / PAUSED -> PUBLISHED; the plot becomes LISTED.")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@PostMapping("/listings/{listingId}/publish")
	public ApiResponse<ManagedListingView> publish(@PathVariable UUID listingId) {
		return ApiResponse.ok("Published", listingService.publish(listingId));
	}

	@Operation(summary = "Pause a listing")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@PostMapping("/listings/{listingId}/pause")
	public ApiResponse<ManagedListingView> pause(@PathVariable UUID listingId) {
		return ApiResponse.ok("Paused", listingService.pause(listingId));
	}

	@Operation(summary = "Close a listing", description = "Only without held / booked / sold units; the plot returns to VERIFIED.")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@PostMapping("/listings/{listingId}/close")
	public ApiResponse<ManagedListingView> close(@PathVariable UUID listingId,
			@RequestBody(required = false) Map<String, String> body) {
		return ApiResponse.ok("Closed", listingService.close(listingId, body == null ? null : body.get("reason")));
	}

	@Operation(summary = "Re-price an available unit")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@PutMapping("/listings/{listingId}/units/{unitId}/price")
	public ApiResponse<UnitView> reprice(@PathVariable UUID listingId, @PathVariable Long unitId,
			@Valid @RequestBody UnitPriceRequest request) {
		return ApiResponse.ok(listingService.reprice(listingId, unitId, request.price()));
	}

	// --- Customers: favorites and inquiries ---------------------------------

	@Operation(summary = "Save a listing")
	@RequirePermission(PermissionCodes.PROPERTY_FAVORITE)
	@PutMapping("/me/favorites/{listingId}")
	public ApiResponse<Void> addFavorite(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable UUID listingId) {
		engagementService.addFavorite(caller.userId(), listingId);
		return ApiResponse.message("Saved");
	}

	@Operation(summary = "Remove a saved listing")
	@RequirePermission(PermissionCodes.PROPERTY_FAVORITE)
	@DeleteMapping("/me/favorites/{listingId}")
	public ApiResponse<Void> removeFavorite(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable UUID listingId) {
		engagementService.removeFavorite(caller.userId(), listingId);
		return ApiResponse.message("Removed");
	}

	@Operation(summary = "My saved listings")
	@RequirePermission(PermissionCodes.PROPERTY_FAVORITE)
	@GetMapping("/me/favorites")
	public ApiResponse<List<ListingView>> favorites(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller) {
		return ApiResponse.ok(engagementService.favorites(caller.userId()));
	}

	@Operation(summary = "Ask about a listing", description = "Goes to the agent who brought the plot.")
	@RequirePermission(PermissionCodes.PROPERTY_INQUIRY_CREATE)
	@PostMapping("/listings/{listingId}/inquiries")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<InquiryView> ask(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable UUID listingId, @Valid @RequestBody InquiryRequest request) {
		return ApiResponse.ok("Sent", engagementService.ask(caller.userId(), listingId, request.message()));
	}

	@Operation(summary = "My inquiries")
	@RequirePermission(PermissionCodes.PROPERTY_INQUIRY_VIEW_OWN)
	@GetMapping("/me/inquiries")
	public ApiResponse<PageResponse<InquiryView>> myInquiries(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(engagementService.myInquiries(caller.userId(),
				PageRequests.of(page, size, null, Map.of(), Sort.unsorted())));
	}

	// --- Staff: leads -----------------------------------------------------------

	@Operation(summary = "Inquiries (leads)", description = "Within LEAD_VIEW scope: OWN = assigned to me.")
	@RequirePermission(PermissionCodes.LEAD_VIEW)
	@GetMapping("/inquiries")
	public ApiResponse<PageResponse<InquiryView>> leads(@RequestParam(required = false) Inquiry.Status status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(engagementService.leads(status,
				PageRequests.of(page, size, null, Map.of(), Sort.by(Sort.Direction.DESC, "createdAt"))));
	}

	@Operation(summary = "Log a walk-in / phone lead", description = "For a customer already on file; assigned to the "
			+ "caller, in their team and branch.")
	@RequirePermission(PermissionCodes.LEAD_CREATE)
	@PostMapping("/inquiries")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<InquiryView> logLead(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody WalkInLeadRequest request) {
		return ApiResponse.ok("Lead logged", engagementService.logLead(caller.userId(), request.listingId(),
				request.customerUserId(), request.message()));
	}

	@Operation(summary = "Work an inquiry", description = "Status (LEAD_UPDATE); re-assign (LEAD_ASSIGN, no LEAD_UPDATE "
			+ "needed) to an active employee holding LEAD_VIEW within the caller's reach. The lead moves to the "
			+ "assignee's team / branch and they are notified.")
	@PreAuthorize("@authz.hasAny('LEAD_UPDATE', 'LEAD_ASSIGN')")
	@PatchMapping("/inquiries/{inquiryId}")
	public ApiResponse<InquiryView> updateLead(@PathVariable Long inquiryId,
			@Valid @RequestBody InquiryUpdateRequest request) {
		return ApiResponse.ok(engagementService.update(inquiryId, request));
	}
}
