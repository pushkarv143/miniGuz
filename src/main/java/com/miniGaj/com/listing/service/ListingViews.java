package com.miniGaj.com.listing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

import com.miniGaj.com.listing.domain.Listing;
import com.miniGaj.com.listing.domain.ListingUnit;
import com.miniGaj.com.listing.domain.ListingUnitRepository;
import com.miniGaj.com.listing.web.ListingDtos.ListingView;
import com.miniGaj.com.listing.web.ListingDtos.ManagedListingView;
import com.miniGaj.com.listing.web.ListingDtos.UnitView;
import com.miniGaj.com.property.api.PropertyApi;
import com.miniGaj.com.property.api.PropertyApi.PlotSnapshot;

import lombok.RequiredArgsConstructor;

/** Builds listing responses (public and staff). */
@Component
@RequiredArgsConstructor
public class ListingViews {

	private final ListingUnitRepository unitRepository;
	private final PropertyApi propertyApi;

	public ListingView publicView(Listing l, Double distanceKm) {
		List<ListingUnit> units = unitRepository.findByListingIdOrderByUnitNoAsc(l.getId());
		PlotSnapshot plot = propertyApi.get(l.getPlotId());
		List<Long> images = plot.media().stream().filter(m -> "IMAGE".equals(m.kind()) || "VIDEO".equals(m.kind()))
				.map(PropertyApi.MediaRef::id).toList();
		Long cover = plot.media().stream().filter(PropertyApi.MediaRef::cover).map(PropertyApi.MediaRef::id).findFirst()
				.orElse(null);
		BigDecimal from = units.stream().map(ListingUnit::getPrice).min(Comparator.naturalOrder()).orElse(null);
		BigDecimal to = units.stream().map(ListingUnit::getPrice).max(Comparator.naturalOrder()).orElse(null);
		int available = (int) units.stream().filter(u -> u.getStatus() == ListingUnit.Status.AVAILABLE).count();
		return new ListingView(l.getUuid(), l.getListingCode(), l.getStatus(), l.getSaleMode(), l.getTitle(),
				l.getDescription(), l.getPlotType(), l.getAreaSqM(), l.getVillage(), l.getDistrict(), l.getState(),
				approx(l.getLatitude()), approx(l.getLongitude()), l.getCurrency(), l.getTokenPercent(), from, to,
				units.size(), available, cover, images, units.stream().map(ListingViews::unit).toList(), distanceKm,
				l.getPublishedAt(), null);
	}

	public ManagedListingView managed(Listing l) {
		PlotSnapshot plot = propertyApi.get(l.getPlotId());
		return new ManagedListingView(publicView(l, null), plot.uuid(), plot.plotCode(), l.getSellerUserId(),
				l.getAgentUserId(), l.getTeamId(), l.getBranchId(), l.getCreatedAt());
	}

	public static UnitView unit(ListingUnit u) {
		return new UnitView(u.getId(), u.getUnitNo(), u.getLabel(), u.getAreaSqM(), u.getPrice(), u.getStatus());
	}

	/** ~1 km precision: enough to place the plot on a map, not enough to find the exact gate. */
	private static BigDecimal approx(BigDecimal coordinate) {
		return coordinate == null ? null : coordinate.setScale(2, RoundingMode.HALF_UP);
	}
}
