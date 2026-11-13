package com.miniGaj.com.property.web;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Sort;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.miniGaj.com.files.FileService;
import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.api.PageRequests;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.security.AuthenticatedOnly;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;
import com.miniGaj.com.property.PropertyEnums.DocumentType;
import com.miniGaj.com.property.PropertyEnums.IdDocumentKind;
import com.miniGaj.com.property.PropertyEnums.PlotStatus;
import com.miniGaj.com.property.VerificationCheck;
import com.miniGaj.com.property.service.PlotDocumentService;
import com.miniGaj.com.property.service.PlotMediaService;
import com.miniGaj.com.property.service.PlotReviewService;
import com.miniGaj.com.property.service.PlotService;
import com.miniGaj.com.property.web.PlotDtos.CheckCatalogItem;
import com.miniGaj.com.property.web.PlotDtos.CheckRequest;
import com.miniGaj.com.property.web.PlotDtos.DocumentReviewRequest;
import com.miniGaj.com.property.web.PlotDtos.DocumentView;
import com.miniGaj.com.property.web.PlotDtos.IdNumberView;
import com.miniGaj.com.property.web.PlotDtos.MediaView;
import com.miniGaj.com.property.web.PlotDtos.PlotDetail;
import com.miniGaj.com.property.web.PlotDtos.PlotRequest;
import com.miniGaj.com.property.web.PlotDtos.PlotRoutingRequest;
import com.miniGaj.com.property.web.PlotDtos.PlotSummary;
import com.miniGaj.com.property.web.PlotDtos.ReasonRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/plots")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Plots", description = "Land registration, KYC documents, media and verification")
public class PlotController {

	private static final Map<String, String> SORTABLE = Map.of("createdAt", "createdAt", "plotCode", "plotCode",
			"askingPrice", "askingPrice", "status", "status");

	private final PlotService plotService;
	private final PlotDocumentService documentService;
	private final PlotMediaService mediaService;
	private final PlotReviewService reviewService;

	// --- Registration -----------------------------------------------------

	@Operation(summary = "Register my plot", description = "Customers register their own land (status DRAFT).")
	@RequirePermission(PermissionCodes.PROPERTY_CREATE)
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PlotDetail> create(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody PlotRequest request) {
		return ApiResponse.ok("Plot registered", plotService.create(caller, null, request));
	}

	@Operation(summary = "Register a plot for a customer", description = "Assisted onboarding by an agent / employee; "
			+ "the plot is stamped with their team and branch, and they keep access to it.")
	@RequirePermission(PermissionCodes.PROPERTY_CREATE)
	@PostMapping("/on-behalf/{ownerUserId}")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PlotDetail> createForOwner(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller, @PathVariable Long ownerUserId,
			@Valid @RequestBody PlotRequest request) {
		return ApiResponse.ok("Plot registered", plotService.create(caller, ownerUserId, request));
	}

	@Operation(summary = "List plots", description = "Within the caller's PROPERTY_UPDATE reach: customers see their own, "
			+ "agents the ones they registered, managers their team / branch.")
	@RequirePermission(PermissionCodes.PROPERTY_UPDATE)
	@GetMapping
	public ApiResponse<PageResponse<PlotSummary>> list(@RequestParam(required = false) PlotStatus status,
			@RequestParam(required = false) String search,
			@Parameter(description = "Only plots not routed to any team / branch yet (online registrations)")
			@RequestParam(defaultValue = "false") boolean unrouted, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, @RequestParam(required = false) String sort) {
		return ApiResponse.ok(plotService.list(status, search, unrouted,
				PageRequests.of(page, size, sort, SORTABLE, Sort.by(Sort.Direction.DESC, "createdAt"))));
	}

	@Operation(summary = "Route a plot to a branch / team", description = "Head office (PROPERTY_APPROVE with ALL scope, "
			+ "or SETTINGS_UPDATE): the branch's reviewers then see it in their queue, and its listings and unassigned "
			+ "leads move along. Used for plots customers register online.")
	@PreAuthorize("@authz.hasAny('PROPERTY_APPROVE', 'SETTINGS_UPDATE')")
	@PutMapping("/{plotId}/routing")
	public ApiResponse<PlotDetail> route(@PathVariable UUID plotId, @Valid @RequestBody PlotRoutingRequest request) {
		return ApiResponse.ok("Plot routed", plotService.route(plotId, request.branchId(), request.teamId()));
	}

	@Operation(summary = "Verification queue", description = "KYC_SUBMITTED plots within the caller's PROPERTY_APPROVE reach.")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@GetMapping("/review-queue")
	public ApiResponse<PageResponse<PlotSummary>> reviewQueue(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(plotService.reviewQueue(
				PageRequests.of(page, size, null, SORTABLE, Sort.by(Sort.Direction.ASC, "kycSubmittedAt"))));
	}

	@Operation(summary = "Land verification checklist")
	@AuthenticatedOnly
	@GetMapping("/verification-checks")
	public ApiResponse<List<CheckCatalogItem>> checkCatalog() {
		return ApiResponse.ok(Arrays.stream(VerificationCheck.values())
				.map(c -> new CheckCatalogItem(c, c.label(), c.mandatory(), c.canBeNotApplicable())).toList());
	}

	@Operation(summary = "Get a plot", description = "Documents (identity numbers masked), media, checks and history.")
	@AuthenticatedOnly
	@GetMapping("/{plotId}")
	public ApiResponse<PlotDetail> get(@PathVariable UUID plotId) {
		return ApiResponse.ok(plotService.get(plotId));
	}

	@Operation(summary = "Update a plot", description = "Land details only while DRAFT / REJECTED; title, description and "
			+ "prices also later.")
	@RequirePermission(PermissionCodes.PROPERTY_UPDATE)
	@PutMapping("/{plotId}")
	public ApiResponse<PlotDetail> update(@PathVariable UUID plotId, @Valid @RequestBody PlotRequest request) {
		return ApiResponse.ok("Plot updated", plotService.update(plotId, request));
	}

	@Operation(summary = "Submit for verification", description = "Needs sale deed, registry, identity and address proof.")
	@RequirePermission(PermissionCodes.PROPERTY_UPDATE)
	@PostMapping("/{plotId}/submit")
	public ApiResponse<PlotDetail> submit(@PathVariable UUID plotId) {
		return ApiResponse.ok("Submitted for verification", plotService.submit(plotId));
	}

	@Operation(summary = "Withdraw a plot")
	@RequirePermission(PermissionCodes.PROPERTY_UPDATE)
	@PostMapping("/{plotId}/withdraw")
	public ApiResponse<PlotDetail> withdraw(@PathVariable UUID plotId, @Valid @RequestBody ReasonRequest request) {
		return ApiResponse.ok("Plot withdrawn", plotService.withdraw(plotId, request.reason()));
	}

	// --- Documents ----------------------------------------------------------

	@Operation(summary = "Upload a KYC document", description = "PDF / JPEG / PNG / WEBP up to 10 MB. Identity proofs need "
			+ "idDocumentKind + idNumber (stored encrypted, shown masked).")
	@RequirePermission(PermissionCodes.PROPERTY_UPDATE)
	@PostMapping(value = "/{plotId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<DocumentView> uploadDocument(@PathVariable UUID plotId, @RequestParam DocumentType type,
			@RequestPart("file") MultipartFile file, @RequestParam(required = false) IdDocumentKind idDocumentKind,
			@RequestParam(required = false) String idNumber) {
		return ApiResponse.ok("Document uploaded", documentService.upload(plotId, type, file, idDocumentKind, idNumber));
	}

	@Operation(summary = "Remove a KYC document")
	@RequirePermission(PermissionCodes.PROPERTY_UPDATE)
	@DeleteMapping("/{plotId}/documents/{documentId}")
	public ApiResponse<Void> deleteDocument(@PathVariable UUID plotId, @PathVariable Long documentId) {
		documentService.delete(plotId, documentId);
		return ApiResponse.message("Document removed");
	}

	@Operation(summary = "Download a KYC document", description = "Owner side or reviewers; every download is audited.")
	@AuthenticatedOnly
	@GetMapping("/{plotId}/documents/{documentId}/file")
	public ResponseEntity<InputStreamResource> downloadDocument(@PathVariable UUID plotId, @PathVariable Long documentId) {
		return stream(documentService.download(plotId, documentId), true);
	}

	@Operation(summary = "Review a KYC document", description = "Reviewers: ACCEPTED or REJECTED (with a note).")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@PutMapping("/{plotId}/documents/{documentId}/review")
	public ApiResponse<DocumentView> reviewDocument(@PathVariable UUID plotId, @PathVariable Long documentId,
			@Valid @RequestBody DocumentReviewRequest request) {
		return ApiResponse.ok(documentService.review(plotId, documentId, request.status(), request.note()));
	}

	@Operation(summary = "Reveal an identity number", description = "Reviewers only; audited.")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@GetMapping("/{plotId}/documents/{documentId}/id-number")
	public ApiResponse<IdNumberView> revealIdNumber(@PathVariable UUID plotId, @PathVariable Long documentId) {
		return ApiResponse.ok(documentService.revealIdNumber(plotId, documentId));
	}

	// --- Media --------------------------------------------------------------

	@Operation(summary = "Upload a photo or video", description = "Images up to 10 MB, videos up to 100 MB. The first "
			+ "image becomes the cover.")
	@RequirePermission(PermissionCodes.PROPERTY_IMAGE_UPLOAD)
	@PostMapping(value = "/{plotId}/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<MediaView> uploadMedia(@PathVariable UUID plotId, @RequestPart("file") MultipartFile file,
			@RequestParam(required = false) String category, @RequestParam(required = false) String caption,
			@RequestParam(required = false) Boolean cover, @RequestParam(required = false) BigDecimal latitude,
			@RequestParam(required = false) BigDecimal longitude) {
		return ApiResponse.ok("Uploaded", mediaService.upload(plotId, file, category, caption, cover, latitude, longitude));
	}

	@Operation(summary = "Remove a photo or video")
	@RequirePermission(PermissionCodes.PROPERTY_IMAGE_UPLOAD)
	@DeleteMapping("/{plotId}/media/{mediaId}")
	public ApiResponse<Void> deleteMedia(@PathVariable UUID plotId, @PathVariable Long mediaId) {
		mediaService.delete(plotId, mediaId);
		return ApiResponse.message("Removed");
	}

	@Operation(summary = "Get a photo or video")
	@AuthenticatedOnly
	@GetMapping("/{plotId}/media/{mediaId}/file")
	public ResponseEntity<InputStreamResource> downloadMedia(@PathVariable UUID plotId, @PathVariable Long mediaId) {
		return stream(mediaService.download(plotId, mediaId), false);
	}

	// --- Verification ---------------------------------------------------------

	@Operation(summary = "Record a land check", description = "Reviewers; PASS / FAIL (with note) / NOT_APPLICABLE.")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@PutMapping("/{plotId}/checks/{check}")
	public ApiResponse<PlotDetail> recordCheck(@PathVariable UUID plotId, @PathVariable VerificationCheck check,
			@Valid @RequestBody CheckRequest request) {
		return ApiResponse.ok(reviewService.recordCheck(plotId, check, request.result(), request.note()));
	}

	@Operation(summary = "Approve (verify) a plot", description = "Needs accepted documents and every mandatory check passed.")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@PostMapping("/{plotId}/approve")
	public ApiResponse<PlotDetail> approve(@PathVariable UUID plotId) {
		return ApiResponse.ok("Plot verified", reviewService.approve(plotId));
	}

	@Operation(summary = "Reject a plot", description = "The owner fixes it and submits again.")
	@RequirePermission(PermissionCodes.PROPERTY_APPROVE)
	@PostMapping("/{plotId}/reject")
	public ApiResponse<PlotDetail> reject(@PathVariable UUID plotId, @Valid @RequestBody ReasonRequest request) {
		return ApiResponse.ok("Plot rejected", reviewService.reject(plotId, request.reason()));
	}

	/** Streams a stored file; documents download as attachments, media displays inline. */
	static ResponseEntity<InputStreamResource> stream(FileService.OpenedFile opened, boolean attachment) {
		ContentDisposition disposition = (attachment ? ContentDisposition.attachment() : ContentDisposition.inline())
				.filename(opened.file().getOriginalName() == null ? opened.file().getId().toString()
						: opened.file().getOriginalName())
				.build();
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(opened.file().getContentType()))
				.contentLength(opened.file().getSizeBytes())
				.header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
				.header("X-Content-Type-Options", "nosniff")
				.header(HttpHeaders.CACHE_CONTROL, "private, no-store")
				.body(new InputStreamResource(opened.content()));
	}
}
