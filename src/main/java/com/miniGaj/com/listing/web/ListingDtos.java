package com.miniGaj.com.listing.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.miniGaj.com.common.Enum.PlotType;
import com.miniGaj.com.listing.domain.Inquiry;
import com.miniGaj.com.listing.domain.Listing;
import com.miniGaj.com.listing.domain.ListingUnit;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Requests and responses of listings, favorites and inquiries. */
public final class ListingDtos {

	private ListingDtos() {
	}

	public record CreateListingRequest(
			@NotNull UUID plotId,
			@NotNull Listing.SaleMode saleMode,
			@NotBlank @Size(max = 150) String title,
			@Size(max = 5000) String description,
			@Schema(description = "WHOLE: the price of the whole plot")
			@Positive @Digits(integer = 17, fraction = 2) BigDecimal price,
			@Schema(description = "SHARED: 2-500 units; their areas may not exceed the plot area")
			@Size(max = 500) List<@Valid UnitRequest> units,
			@Schema(description = "Booking token as % of the unit price (default 10)")
			@DecimalMin("0.5") @DecimalMax("100") BigDecimal tokenPercent) {
	}

	public record UnitRequest(
			@Size(max = 50) String label,
			@NotNull @Positive @Digits(integer = 14, fraction = 2) BigDecimal areaSqM,
			@NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal price) {
	}

	public record UnitPriceRequest(@NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal price) {
	}

	public record UnitView(Long id, int unitNo, String label, BigDecimal areaSqM, BigDecimal price,
			ListingUnit.Status status) {
	}

	/** Public view: no seller identity, location rounded to ~1 km until a booking. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record ListingView(
			UUID id,
			String listingCode,
			Listing.Status status,
			Listing.SaleMode saleMode,
			String title,
			String description,
			PlotType plotType,
			BigDecimal areaSqM,
			String village,
			String district,
			String state,
			BigDecimal approxLatitude,
			BigDecimal approxLongitude,
			String currency,
			BigDecimal tokenPercent,
			BigDecimal priceFrom,
			BigDecimal priceTo,
			int unitsTotal,
			int unitsAvailable,
			Long coverMediaId,
			List<Long> mediaIds,
			List<UnitView> units,
			Double distanceKm,
			Instant publishedAt,
			@Schema(description = "Signed-in customers: whether it is in their saved listings") Boolean favorite) {

		public ListingView withFavorite(boolean saved) {
			return new ListingView(id, listingCode, status, saleMode, title, description, plotType, areaSqM, village,
					district, state, approxLatitude, approxLongitude, currency, tokenPercent, priceFrom, priceTo, unitsTotal,
					unitsAvailable, coverMediaId, mediaIds, units, distanceKm, publishedAt, saved);
		}
	}

	/** Staff view: adds who sells and who brought the plot. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record ManagedListingView(ListingView listing, UUID plotId, String plotCode, Long sellerUserId,
			Long agentUserId, Long teamId, Long branchId, Instant createdAt) {
	}

	public record InquiryRequest(@NotBlank @Size(max = 2000) String message) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record InquiryView(Long id, UUID listingId, String listingCode, String listingTitle, Long customerUserId,
			String customerName, String customerPhone, String message, Inquiry.Status status, Long assignedToUserId,
			Instant createdAt) {
	}

	/** A lead taken by staff from a walk-in or a phone call, for a customer already on file. */
	public record WalkInLeadRequest(@NotNull UUID listingId, @NotNull Long customerUserId,
			@NotBlank @Size(max = 2000) String message) {
	}

	public record InquiryUpdateRequest(Inquiry.Status status, Long assignedToUserId) {
	}
}
