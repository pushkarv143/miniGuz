package com.miniGaj.com.listing.service;

import org.springframework.stereotype.Component;

import com.miniGaj.com.common.outbox.OutboxHandler;
import com.miniGaj.com.listing.domain.Inquiry;
import com.miniGaj.com.listing.domain.InquiryRepository;
import com.miniGaj.com.listing.domain.Listing;
import com.miniGaj.com.listing.domain.ListingRepository;
import com.miniGaj.com.property.api.PropertyApi;
import com.miniGaj.com.property.api.PropertyApi.PlotSnapshot;

import lombok.RequiredArgsConstructor;

/**
 * A plot was routed to another team / branch: its listings follow, and so do their leads
 * nobody works yet (assigned leads stay with their assignee). Reads the plot as it is now,
 * so retries and out-of-order deliveries end in the same state.
 */
@Component
@RequiredArgsConstructor
public class ListingRoutingHandler implements OutboxHandler {

	private final ListingRepository listingRepository;
	private final InquiryRepository inquiryRepository;
	private final PropertyApi propertyApi;

	@Override
	public String eventType() {
		return PropertyApi.EVENT_PLOT_ROUTED;
	}

	@Override
	public void handle(Message message) {
		PlotSnapshot plot = propertyApi.get(message.number("plotId"));
		for (Listing listing : listingRepository.findByPlotId(plot.id())) {
			listing.setTeamId(plot.teamId());
			listing.setBranchId(plot.branchId());
			for (Inquiry lead : inquiryRepository.findByListingIdAndAssignedToUserIdIsNull(listing.getId())) {
				lead.setTeamId(plot.teamId());
				lead.setBranchId(plot.branchId());
			}
		}
	}
}
