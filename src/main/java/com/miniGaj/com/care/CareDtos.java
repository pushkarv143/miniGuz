package com.miniGaj.com.care;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

public final class CareDtos {

	private CareDtos() {
	}

	public record ContractRequest(@NotNull UUID plotId, @NotNull CareContract.Plan plan) {
	}

	public record ActivateRequest(@NotNull Long inspectorUserId, @NotNull LocalDate startDate) {
	}

	public record CancelRequest(@NotBlank @Size(max = 500) String reason) {
	}

	public record InspectionRequest(@NotNull @PastOrPresent LocalDate inspectedOn, @NotNull Boolean boundaryIntact,
			@NotNull Boolean encroachmentFound, @NotBlank @Size(max = 2000) String remarks,
			@DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
			@DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record InspectionView(Long id, Long inspectorUserId, LocalDate inspectedOn, boolean boundaryIntact,
			boolean encroachmentFound, String remarks, boolean hasPhoto, BigDecimal latitude, BigDecimal longitude) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record ContractView(UUID id, String plotCode, String plotTitle, String village, String district,
			CareContract.Plan plan, CareContract.Status status, BigDecimal annualPrice, int inspectionIntervalDays,
			LocalDate startDate, LocalDate endDate, LocalDate nextInspectionDue, boolean inspectionOverdue,
			Long customerUserId, Long inspectorUserId, String cancelReason, List<InspectionView> inspections) {
	}
}
