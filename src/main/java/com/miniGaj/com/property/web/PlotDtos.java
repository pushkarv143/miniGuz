package com.miniGaj.com.property.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.miniGaj.com.common.Enum.PlotType;
import com.miniGaj.com.property.PropertyEnums.AreaUnit;
import com.miniGaj.com.property.PropertyEnums.CheckResult;
import com.miniGaj.com.property.PropertyEnums.DocumentStatus;
import com.miniGaj.com.property.PropertyEnums.DocumentType;
import com.miniGaj.com.property.PropertyEnums.Facing;
import com.miniGaj.com.property.PropertyEnums.IdDocumentKind;
import com.miniGaj.com.property.PropertyEnums.MediaKind;
import com.miniGaj.com.property.PropertyEnums.OnboardType;
import com.miniGaj.com.property.PropertyEnums.PlotShape;
import com.miniGaj.com.property.PropertyEnums.PlotStatus;
import com.miniGaj.com.property.VerificationCheck;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** Requests and responses of the plot APIs. Plots are addressed by their public UUID. */
public final class PlotDtos {

	private PlotDtos() {
	}

	/** Create / full update. Land data can only change while the plot is DRAFT or REJECTED. */
	public record PlotRequest(
			@Size(max = 150) String title,
			@Size(max = 5000) String description,
			@NotNull PlotType plotType,
			@NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal area,
			@NotNull AreaUnit areaUnit,
			PlotShape shape,
			Facing facing,
			Boolean cornerPlot,
			@Positive @Digits(integer = 4, fraction = 2) BigDecimal roadWidthFt,
			@Size(max = 200) String addressLine,
			@Size(max = 100) String village,
			@Size(max = 100) String tehsil,
			@Size(max = 100) String district,
			@NotBlank @Size(max = 100) String state,
			@Pattern(regexp = "^[A-Z]{2}$", message = "must be a 2-letter country code") String country,
			@Size(max = 10) String postalCode,
			@Size(max = 200) String landmark,
			@DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
			@DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
			@Size(max = 50) String khasraNumber,
			@Size(max = 50) String khataNumber,
			@Size(max = 50) String surveyNumber,
			@Size(max = 50) String plotNumber,
			@Size(max = 50) String registryNumber,
			@PositiveOrZero @Digits(integer = 17, fraction = 2) BigDecimal askingPrice,
			@PositiveOrZero @Digits(integer = 17, fraction = 2) BigDecimal marketValue,
			@PositiveOrZero @Digits(integer = 17, fraction = 2) BigDecimal governmentRate) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record PlotSummary(
			UUID id,
			String plotCode,
			PlotStatus status,
			String title,
			PlotType plotType,
			BigDecimal area,
			AreaUnit areaUnit,
			BigDecimal areaSqM,
			String village,
			String district,
			String state,
			BigDecimal askingPrice,
			Long ownerUserId,
			Long registeredByUserId,
			OnboardType onboardType,
			Instant createdAt,
			@Schema(description = "When it was last submitted for verification (queue order)") Instant kycSubmittedAt,
			@Schema(description = "Team / branch it is routed to; both empty = not routed yet") Long teamId,
			Long branchId) {
	}

	/** Routes a plot to the branch (and optionally team) that verifies, lists and sells it. */
	public record PlotRoutingRequest(@NotNull Long branchId, Long teamId) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record PlotDetail(
			PlotSummary summary,
			String description,
			PlotShape shape,
			Facing facing,
			boolean cornerPlot,
			BigDecimal roadWidthFt,
			String addressLine,
			String tehsil,
			String country,
			String postalCode,
			String landmark,
			BigDecimal latitude,
			BigDecimal longitude,
			String khasraNumber,
			String khataNumber,
			String surveyNumber,
			String plotNumber,
			String registryNumber,
			BigDecimal marketValue,
			BigDecimal governmentRate,
			Long teamId,
			Long branchId,
			Instant kycSubmittedAt,
			Instant verifiedAt,
			String rejectionReason,
			List<DocumentType> missingDocuments,
			List<DocumentView> documents,
			List<MediaView> media,
			List<CheckView> checks,
			List<StatusView> history) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record DocumentView(Long id, DocumentType type, String fileName, String contentType, long sizeBytes,
			IdDocumentKind idDocumentKind, String idNumberMasked, DocumentStatus status, String reviewNote,
			Instant reviewedAt, Instant createdAt) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record MediaView(Long id, MediaKind kind, String contentType, String category, String caption, boolean cover,
			int sortOrder, BigDecimal latitude, BigDecimal longitude, Instant createdAt) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record CheckView(VerificationCheck code, String label, boolean mandatory, CheckResult result, String note,
			Long checkedBy, Instant checkedAt) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record StatusView(PlotStatus from, PlotStatus to, Long changedBy, String reason, Instant at) {
	}

	public record CheckCatalogItem(VerificationCheck code, String label, boolean mandatory, boolean canBeNotApplicable) {
	}

	public record DocumentReviewRequest(
			@Schema(description = "ACCEPTED or REJECTED") @NotNull DocumentStatus status,
			@Size(max = 500) String note) {
	}

	public record CheckRequest(@NotNull CheckResult result, @Size(max = 500) String note) {
	}

	public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
	}

	public record IdNumberView(IdDocumentKind kind, String number) {
	}
}
