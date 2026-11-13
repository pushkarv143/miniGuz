package com.miniGaj.com.listing.service;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.listing.api.ListingApi;
import com.miniGaj.com.listing.domain.Listing;
import com.miniGaj.com.listing.domain.ListingRepository;
import com.miniGaj.com.listing.domain.ListingUnit;
import com.miniGaj.com.listing.domain.ListingUnitRepository;
import com.miniGaj.com.property.api.PropertyApi;

import lombok.RequiredArgsConstructor;

/**
 * Unit state changes for bookings. Every change locks the unit row first, so two
 * buyers racing for the same unit get one success and one CONFLICT - on any number
 * of application instances.
 */
@Service
@RequiredArgsConstructor
public class ListingApiImpl implements ListingApi {

	private final ListingRepository listingRepository;
	private final ListingUnitRepository unitRepository;
	private final PropertyApi propertyApi;

	@Override
	@Transactional(readOnly = true)
	public UnitSnapshot unit(Long unitId) {
		ListingUnit unit = unitRepository.findById(unitId).orElseThrow(ListingApiImpl::unitNotFound);
		return snapshot(unit, listingRepository.findById(unit.getListingId()).orElseThrow());
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public UnitSnapshot hold(UUID listingId, Long unitId, Long buyerId, Instant until) {
		Listing listing = listingRepository.findByUuid(listingId)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Listing not found"));
		if (listing.getStatus() != Listing.Status.PUBLISHED) {
			throw new ApiException(ErrorCode.CONFLICT, "This listing is not open for booking");
		}
		if (listing.getSellerUserId().equals(buyerId)) {
			throw new ApiException(ErrorCode.CONFLICT, "You cannot book your own plot");
		}
		ListingUnit unit = unitRepository.findByIdForUpdate(unitId)
				.filter(u -> u.getListingId().equals(listing.getId()))
				.orElseThrow(ListingApiImpl::unitNotFound);
		if (unit.getStatus() != ListingUnit.Status.AVAILABLE) {
			throw new ApiException(ErrorCode.CONFLICT, "This unit was just taken by another buyer");
		}
		unit.setStatus(ListingUnit.Status.HELD);
		unit.setHeldByUserId(buyerId);
		unit.setHeldUntil(until);
		return snapshot(unit, listing);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void markBooked(Long unitId, Long buyerId) {
		ListingUnit unit = lock(unitId);
		if (unit.getStatus() != ListingUnit.Status.HELD || !buyerId.equals(unit.getHeldByUserId())) {
			throw new ApiException(ErrorCode.CONFLICT, "The unit is no longer held for this buyer");
		}
		unit.setStatus(ListingUnit.Status.BOOKED);
		unit.setHeldUntil(null);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void release(Long unitId) {
		ListingUnit unit = lock(unitId);
		if (unit.getStatus() == ListingUnit.Status.SOLD) {
			throw new ApiException(ErrorCode.CONFLICT, "A sold unit cannot be released");
		}
		unit.setStatus(ListingUnit.Status.AVAILABLE);
		unit.setHeldByUserId(null);
		unit.setHeldUntil(null);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void markSold(Long unitId, Long by) {
		ListingUnit unit = lock(unitId);
		if (unit.getStatus() != ListingUnit.Status.BOOKED) {
			throw new ApiException(ErrorCode.CONFLICT, "Only BOOKED units can be sold");
		}
		unit.setStatus(ListingUnit.Status.SOLD);
		unitRepository.flush();
		if (unitRepository.countByListingIdAndStatusNot(unit.getListingId(), ListingUnit.Status.SOLD) == 0) {
			Listing listing = listingRepository.findByIdForUpdate(unit.getListingId()).orElseThrow();
			listing.setStatus(Listing.Status.SOLD_OUT);
			listing.setClosedAt(Instant.now());
			propertyApi.markSold(listing.getPlotId(), by);
		}
	}

	private ListingUnit lock(Long unitId) {
		return unitRepository.findByIdForUpdate(unitId).orElseThrow(ListingApiImpl::unitNotFound);
	}

	private static UnitSnapshot snapshot(ListingUnit u, Listing l) {
		return new UnitSnapshot(u.getId(), u.getUnitNo(), u.getLabel(), u.getAreaSqM(), u.getPrice(), u.getStatus().name(),
				l.getId(), l.getUuid(), l.getListingCode(), l.getTitle(), l.getTokenPercent(), l.getSellerUserId(),
				l.getAgentUserId(), l.getTeamId(), l.getBranchId(), l.getPlotId());
	}

	private static ApiException unitNotFound() {
		return new ApiException(ErrorCode.NOT_FOUND, "Unit not found");
	}
}
