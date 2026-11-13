package com.miniGaj.com.listing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.common.db.Sequences;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.listing.domain.Listing;
import com.miniGaj.com.listing.domain.ListingRepository;
import com.miniGaj.com.listing.domain.ListingUnit;
import com.miniGaj.com.listing.domain.ListingUnitRepository;
import com.miniGaj.com.listing.web.ListingDtos.CreateListingRequest;
import com.miniGaj.com.listing.web.ListingDtos.ManagedListingView;
import com.miniGaj.com.listing.web.ListingDtos.UnitRequest;
import com.miniGaj.com.listing.web.ListingDtos.UnitView;
import com.miniGaj.com.notification.NotificationService;
import com.miniGaj.com.property.PropertyEnums.PlotStatus;
import com.miniGaj.com.property.api.PropertyApi;
import com.miniGaj.com.property.api.PropertyApi.PlotSnapshot;

import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;

/**
 * Staff side of listings (the original "publish business plot" + inventory):
 * PROPERTY_APPROVE holders publish verified plots - never their own (maker-checker
 * is enforced by the property module).
 */
@Service
@RequiredArgsConstructor
public class ListingService {

	private static final DateTimeFormatter YEAR = DateTimeFormatter.ofPattern("yy").withZone(ZoneOffset.UTC);

	private final ListingRepository listingRepository;
	private final ListingUnitRepository unitRepository;
	private final PropertyApi propertyApi;
	private final ListingViews views;
	private final AuthorizationService authorizationService;
	private final AuditService auditService;
	private final NotificationService notifications;
	private final Sequences sequences;
	private final Clock clock;

	@Transactional
	public ManagedListingView create(AuthenticatedUser caller, CreateListingRequest request) {
		PlotSnapshot plot = propertyApi.requirePublishable(request.plotId());
		if (plot.status() != PlotStatus.VERIFIED) {
			throw new ApiException(ErrorCode.CONFLICT, "Only VERIFIED plots can be listed (plot is " + plot.status() + ")");
		}
		List<UnitRequest> units = unitsFor(request, plot);

		Listing listing = new Listing();
		listing.setListingCode("LST-" + YEAR.format(clock.instant()) + "-"
				+ String.format("%06d", sequences.next("listing_code_seq")));
		listing.setPlotId(plot.id());
		listing.setStatus(Listing.Status.DRAFT);
		listing.setSaleMode(request.saleMode());
		listing.setTitle(request.title().trim());
		listing.setDescription(request.description() == null ? plot.description() : request.description().trim());
		listing.setPlotType(plot.plotType());
		listing.setAreaSqM(plot.areaSqM());
		listing.setVillage(plot.village());
		listing.setDistrict(plot.district());
		listing.setState(plot.state());
		listing.setLatitude(plot.latitude());
		listing.setLongitude(plot.longitude());
		listing.setSellerUserId(plot.ownerUserId());
		listing.setAgentUserId(plot.registeredByUserId());
		listing.setTeamId(plot.teamId());
		listing.setBranchId(plot.branchId());
		if (request.tokenPercent() != null) {
			listing.setTokenPercent(request.tokenPercent());
		}
		listing.setCreatedBy(caller.userId());
		try {
			listing = listingRepository.saveAndFlush(listing);
		} catch (org.springframework.dao.DataIntegrityViolationException e) {
			throw new ApiException(ErrorCode.CONFLICT, "This plot already has an open listing");
		}
		int no = 1;
		for (UnitRequest u : units) {
			ListingUnit unit = new ListingUnit();
			unit.setListingId(listing.getId());
			unit.setUnitNo(no++);
			unit.setLabel(u.label() == null || u.label().isBlank() ? "Unit " + unit.getUnitNo() : u.label().trim());
			unit.setAreaSqM(u.areaSqM().setScale(2, RoundingMode.HALF_UP));
			unit.setPrice(u.price());
			unitRepository.save(unit);
		}
		auditService.record(caller.userId(), AuditAction.PLOT_STATUS_CHANGED, "LISTING", listing.getListingCode(), null,
				Map.of("created", true, "plot", plot.plotCode(), "units", units.size()));
		return views.managed(listing);
	}

	/** DRAFT / PAUSED -> PUBLISHED. The first publication marks the plot LISTED. */
	@Transactional
	public ManagedListingView publish(UUID listingId) {
		Listing listing = loadManaged(listingId);
		if (listing.getStatus() != Listing.Status.DRAFT && listing.getStatus() != Listing.Status.PAUSED) {
			throw new ApiException(ErrorCode.CONFLICT, "A " + listing.getStatus() + " listing cannot be published");
		}
		if (listing.getStatus() == Listing.Status.DRAFT) {
			propertyApi.markListed(listing.getPlotId(), callerId());
			listing.setPublishedAt(clock.instant());
			notifications.notifyUser(listing.getSellerUserId(), "Your plot is now listed",
					"Listing " + listing.getListingCode() + " (" + listing.getTitle() + ") is live. We will keep you posted"
							+ " about interest and bookings.",
					"MiniGaj: your plot is listed as " + listing.getListingCode() + ".", "LISTING", listing.getListingCode());
		}
		listing.setStatus(Listing.Status.PUBLISHED);
		return views.managed(listing);
	}

	@Transactional
	public ManagedListingView pause(UUID listingId) {
		Listing listing = loadManaged(listingId);
		if (listing.getStatus() != Listing.Status.PUBLISHED) {
			throw new ApiException(ErrorCode.CONFLICT, "Only PUBLISHED listings can be paused");
		}
		listing.setStatus(Listing.Status.PAUSED);
		return views.managed(listing);
	}

	/** Takes the listing off the market. Not possible while units are held or booked. */
	@Transactional
	public ManagedListingView close(UUID listingId, String reason) {
		Listing listing = loadManaged(listingId);
		if (!listing.getStatus().isOpen()) {
			throw new ApiException(ErrorCode.CONFLICT, "The listing is already " + listing.getStatus());
		}
		if (unitRepository.countByListingIdAndStatusIn(listing.getId(),
				List.of(ListingUnit.Status.HELD, ListingUnit.Status.BOOKED, ListingUnit.Status.SOLD)) > 0) {
			throw new ApiException(ErrorCode.CONFLICT, "Units are held, booked or sold; cancel those bookings first");
		}
		boolean wasListed = listing.getPublishedAt() != null;
		listing.setStatus(Listing.Status.CLOSED);
		listing.setClosedAt(clock.instant());
		if (wasListed) {
			propertyApi.markUnlisted(listing.getPlotId(), callerId(), reason);
		}
		return views.managed(listing);
	}

	/** Re-price an AVAILABLE unit. */
	@Transactional
	public UnitView reprice(UUID listingId, Long unitId, BigDecimal price) {
		Listing listing = loadManaged(listingId);
		ListingUnit unit = unitRepository.findByIdAndListingId(unitId, listing.getId())
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Unit not found"));
		if (unit.getStatus() != ListingUnit.Status.AVAILABLE) {
			throw new ApiException(ErrorCode.CONFLICT, "Only AVAILABLE units can be re-priced");
		}
		unit.setPrice(price);
		return ListingViews.unit(unit);
	}

	@Transactional(readOnly = true)
	public ManagedListingView getManaged(UUID listingId) {
		return views.managed(loadManaged(listingId));
	}

	/** Staff list within the caller's PROPERTY_APPROVE reach, any status. */
	@Transactional(readOnly = true)
	public PageResponse<ManagedListingView> listManaged(Listing.Status status, Pageable pageable) {
		AccessScope scope = authorizationService.listScope(PermissionCodes.PROPERTY_APPROVE);
		Specification<Listing> spec = (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (status != null) {
				where.add(cb.equal(root.get("status"), status));
			}
			if (scope.scope() != PermissionScope.ALL) {
				List<Predicate> reach = new ArrayList<>();
				reach.add(cb.equal(root.get("sellerUserId"), scope.userId()));
				reach.add(cb.equal(root.get("agentUserId"), scope.userId()));
				if (scope.scope() == PermissionScope.TEAM && scope.teamId() != null) {
					reach.add(cb.equal(root.get("teamId"), scope.teamId()));
				}
				if (scope.scope() == PermissionScope.BRANCH && scope.branchId() != null) {
					reach.add(cb.equal(root.get("branchId"), scope.branchId()));
				}
				where.add(cb.or(reach.toArray(Predicate[]::new)));
			}
			return cb.and(where.toArray(Predicate[]::new));
		};
		return PageResponse.of(listingRepository.findAll(spec, pageable), views::managed);
	}

	private Listing loadManaged(UUID listingId) {
		Listing listing = listingRepository.findByUuid(listingId)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Listing not found"));
		authorizationService.requireScope(PermissionCodes.PROPERTY_APPROVE, listing::isReachedBy,
				"listing " + listing.getListingCode());
		return listing;
	}

	private static List<UnitRequest> unitsFor(CreateListingRequest request, PlotSnapshot plot) {
		if (request.saleMode() == Listing.SaleMode.WHOLE) {
			if (request.price() == null) {
				throw new ApiException(ErrorCode.VALIDATION_FAILED, "price is required for a WHOLE listing");
			}
			return List.of(new UnitRequest("Whole plot", plot.areaSqM(), request.price()));
		}
		List<UnitRequest> units = request.units() == null ? List.of() : request.units();
		if (units.size() < 2) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "A SHARED listing needs at least 2 units");
		}
		BigDecimal total = units.stream().map(UnitRequest::areaSqM).reduce(BigDecimal.ZERO, BigDecimal::add);
		if (total.compareTo(plot.areaSqM()) > 0) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Units cover " + total + " sq m but the plot has "
					+ plot.areaSqM() + " sq m");
		}
		return units;
	}

	private static Long callerId() {
		return com.miniGaj.com.iam.security.CurrentUser.get().orElseThrow().userId();
	}
}
