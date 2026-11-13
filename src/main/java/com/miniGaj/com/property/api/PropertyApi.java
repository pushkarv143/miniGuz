package com.miniGaj.com.property.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.miniGaj.com.common.Enum.PlotType;
import com.miniGaj.com.files.FileService;
import com.miniGaj.com.property.PropertyEnums.PlotStatus;

/**
 * What other modules (listings, bookings, portfolio, care) may ask of the property
 * module. They never touch its tables or entities directly.
 */
public interface PropertyApi {

	/** Event published (outbox) when a plot is routed to another team / branch; payload {@code plotId}. */
	String EVENT_PLOT_ROUTED = "PLOT_ROUTED";

	/** The facts a listing needs about a plot. */
	record PlotSnapshot(Long id, UUID uuid, String plotCode, PlotStatus status, Long ownerUserId,
			Long registeredByUserId, Long teamId, Long branchId, PlotType plotType, BigDecimal areaSqM, String title,
			String description, String village, String district, String state, BigDecimal latitude,
			BigDecimal longitude, BigDecimal marketValue, List<MediaRef> media) {
	}

	record MediaRef(Long id, String kind, boolean cover) {
	}

	/**
	 * Loads a plot and checks that the caller may publish it (PROPERTY_APPROVE reaching it,
	 * maker-checker).
	 */
	PlotSnapshot requirePublishable(UUID plotId);

	PlotSnapshot get(Long plotId);

	/** By public id, without an access check (callers decide who may act on it). */
	PlotSnapshot getByUuid(UUID plotId);

	/** VERIFIED -> LISTED. */
	void markListed(Long plotId, Long by);

	/** LISTED -> VERIFIED (listing closed without a sale). */
	void markUnlisted(Long plotId, Long by, String reason);

	/** LISTED -> SOLD (every unit of its listing sold). */
	void markSold(Long plotId, Long by);

	/** Opens one photo/video of a plot (callers decide whether it may be shown). */
	FileService.OpenedFile openMedia(Long plotId, Long mediaId);
}
