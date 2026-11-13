package com.miniGaj.com.listing.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** What the booking module may do with listing units. */
public interface ListingApi {

	record UnitSnapshot(Long unitId, int unitNo, String label, BigDecimal areaSqM, BigDecimal price, String status,
			Long listingId, UUID listingUuid, String listingCode, String title, BigDecimal tokenPercent,
			Long sellerUserId, Long agentUserId, Long teamId, Long branchId, Long plotId) {
	}

	UnitSnapshot unit(Long unitId);

	/**
	 * AVAILABLE -> HELD for {@code buyerId} until {@code until}. The listing must be
	 * PUBLISHED and the buyer may not be the seller.
	 *
	 * @throws com.miniGaj.com.iam.exception.ApiException CONFLICT when the unit is taken
	 */
	UnitSnapshot hold(UUID listingId, Long unitId, Long buyerId, Instant until);

	/** HELD -> BOOKED (token paid). */
	void markBooked(Long unitId, Long buyerId);

	/** HELD / BOOKED -> AVAILABLE (hold expired, booking cancelled). */
	void release(Long unitId);

	/** BOOKED -> SOLD; the last sold unit closes the listing (SOLD_OUT) and marks the plot SOLD. */
	void markSold(Long unitId, Long by);
}
