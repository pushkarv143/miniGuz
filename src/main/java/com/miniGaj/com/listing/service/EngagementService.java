package com.miniGaj.com.listing.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.ResourceRef;
import com.miniGaj.com.listing.domain.Favorite;
import com.miniGaj.com.listing.domain.FavoriteRepository;
import com.miniGaj.com.listing.domain.Inquiry;
import com.miniGaj.com.listing.domain.InquiryRepository;
import com.miniGaj.com.listing.domain.Listing;
import com.miniGaj.com.listing.domain.ListingRepository;
import com.miniGaj.com.listing.web.ListingDtos.InquiryUpdateRequest;
import com.miniGaj.com.listing.web.ListingDtos.InquiryView;
import com.miniGaj.com.listing.web.ListingDtos.ListingView;
import com.miniGaj.com.notification.NotificationService;

import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;

/** Customer interest: saved listings and questions (inquiries become leads). */
@Service
@RequiredArgsConstructor
public class EngagementService {

	private final FavoriteRepository favoriteRepository;
	private final InquiryRepository inquiryRepository;
	private final ListingRepository listingRepository;
	private final ListingSearchService searchService;
	private final ListingViews views;
	private final AppUserRepository userRepository;
	private final AuthorizationService authorizationService;
	private final NotificationService notifications;
	private final Clock clock;

	// --- Favorites ----------------------------------------------------------

	@Transactional
	public void addFavorite(Long userId, UUID listingId) {
		Listing listing = searchService.loadPublic(listingId);
		Favorite.Key key = new Favorite.Key(userId, listing.getId());
		if (!favoriteRepository.existsById(key)) {
			Favorite favorite = new Favorite();
			favorite.setUserId(userId);
			favorite.setListingId(listing.getId());
			favorite.setCreatedAt(clock.instant());
			favoriteRepository.save(favorite);
		}
	}

	@Transactional
	public void removeFavorite(Long userId, UUID listingId) {
		listingRepository.findByUuid(listingId)
				.ifPresent(l -> favoriteRepository.deleteById(new Favorite.Key(userId, l.getId())));
	}

	@Transactional(readOnly = true)
	public List<ListingView> favorites(Long userId) {
		return favoriteRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
				.map(f -> listingRepository.findById(f.getListingId()).orElse(null))
				.filter(l -> l != null && l.getStatus() != Listing.Status.DRAFT)
				.map(l -> views.publicView(l, null).withFavorite(true))
				.toList();
	}

	// --- Inquiries ----------------------------------------------------------

	@Transactional
	public InquiryView ask(Long customerId, UUID listingId, String message) {
		Listing listing = searchService.loadPublic(listingId);
		Inquiry inquiry = new Inquiry();
		inquiry.setListingId(listing.getId());
		inquiry.setCustomerUserId(customerId);
		inquiry.setMessage(message.trim());
		// The agent who brought the plot follows up; otherwise the listing's team picks it up.
		inquiry.setAssignedToUserId(listing.getAgentUserId());
		inquiry.setTeamId(listing.getTeamId());
		inquiry.setBranchId(listing.getBranchId());
		inquiry = inquiryRepository.save(inquiry);
		if (listing.getAgentUserId() != null) {
			notifications.notifyUser(listing.getAgentUserId(), "New inquiry on " + listing.getListingCode(),
					"A customer asked about " + listing.getTitle() + ":\n\n" + inquiry.getMessage(), null, "INQUIRY",
					inquiry.getId());
		}
		return view(inquiry, listing, false);
	}

	/** Staff log a lead from a walk-in or phone call; it is assigned to them, in their team / branch. */
	@Transactional
	public InquiryView logLead(Long staffUserId, UUID listingId, Long customerUserId, String message) {
		Listing listing = searchService.loadPublic(listingId);
		AppUser customer = userRepository.findById(customerUserId)
				.filter(u -> u.getUserType() == UserType.CUSTOMER && u.getDeletedAt() == null)
				.orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND, "Customer not found"));
		AppUser staff = userRepository.findById(staffUserId).orElseThrow();
		Inquiry inquiry = new Inquiry();
		inquiry.setListingId(listing.getId());
		inquiry.setCustomerUserId(customer.getId());
		inquiry.setMessage(message.trim());
		inquiry.setAssignedToUserId(staff.getId());
		inquiry.setTeamId(staff.getTeam() == null ? null : staff.getTeam().getId());
		inquiry.setBranchId(staff.getBranch() == null ? null : staff.getBranch().getId());
		authorizationService.requireAccess(PermissionCodes.LEAD_CREATE, inquiry.leadRef());
		return view(inquiryRepository.save(inquiry), listing, true);
	}

	@Transactional(readOnly = true)
	public PageResponse<InquiryView> myInquiries(Long customerId, Pageable pageable) {
		return PageResponse.of(inquiryRepository.findByCustomerUserIdOrderByCreatedAtDesc(customerId, pageable),
				i -> view(i, listingRepository.findById(i.getListingId()).orElseThrow(), false));
	}

	/** Leads for staff, within LEAD_VIEW scope (OWN = assigned to me). */
	@Transactional(readOnly = true)
	public PageResponse<InquiryView> leads(Inquiry.Status status, Pageable pageable) {
		AccessScope scope = authorizationService.listScope(PermissionCodes.LEAD_VIEW);
		Specification<Inquiry> spec = (root, query, cb) -> {
			List<Predicate> where = new java.util.ArrayList<>();
			if (status != null) {
				where.add(cb.equal(root.get("status"), status));
			}
			if (scope.scope() != PermissionScope.ALL) {
				List<Predicate> reach = new java.util.ArrayList<>();
				reach.add(cb.equal(root.get("assignedToUserId"), scope.userId()));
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
		return PageResponse.of(inquiryRepository.findAll(spec, pageable),
				i -> view(i, listingRepository.findById(i.getListingId()).orElseThrow(), true));
	}

	/**
	 * Status by whoever works the lead (LEAD_UPDATE); re-assignment by LEAD_ASSIGN alone (a
	 * marketing manager routes leads without working them). The assignee must be an active
	 * employee who can see leads, within the assigner's LEAD_ASSIGN reach; the lead moves to
	 * their team / branch, and they are told.
	 */
	@Transactional
	public InquiryView update(Long inquiryId, InquiryUpdateRequest request) {
		Inquiry inquiry = inquiryRepository.findById(inquiryId)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Inquiry not found"));
		boolean reassign = request.assignedToUserId() != null
				&& !request.assignedToUserId().equals(inquiry.getAssignedToUserId());
		if (request.status() != null || !reassign) {
			authorizationService.requireAccess(PermissionCodes.LEAD_UPDATE, inquiry.leadRef());
		}
		Listing listing = listingRepository.findById(inquiry.getListingId()).orElseThrow();
		if (reassign) {
			authorizationService.requireAccess(PermissionCodes.LEAD_ASSIGN, inquiry.leadRef());
			AppUser assignee = userRepository.findById(request.assignedToUserId())
					.filter(u -> u.getUserType() == UserType.BACK_OFFICE && u.getStatus() == UserStatus.ACTIVE
							&& u.getDeletedAt() == null)
					.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Assignee must be an active employee"));
			if (!authorizationService.hasPermission(assignee.getId(), PermissionCodes.LEAD_VIEW)) {
				throw new ApiException(ErrorCode.VALIDATION_FAILED,
						assignee.getFullName() + " cannot see leads (needs LEAD_VIEW); choose someone who works leads");
			}
			Long teamId = assignee.getTeam() == null ? null : assignee.getTeam().getId();
			Long branchId = assignee.getBranch() == null ? null : assignee.getBranch().getId();
			// Leads are handed to people within the assigner's own reach, never out of it.
			authorizationService.requireAccess(PermissionCodes.LEAD_ASSIGN,
					new ResourceRef(assignee.getId(), teamId, branchId));
			inquiry.setAssignedToUserId(assignee.getId());
			inquiry.setTeamId(teamId);
			inquiry.setBranchId(branchId);
			notifications.notifyUser(assignee.getId(), "Lead assigned to you: " + listing.getListingCode(),
					"A lead on " + listing.getTitle() + " (" + listing.getListingCode() + ") is now yours:\n\n"
							+ inquiry.getMessage(),
					null, "INQUIRY", inquiry.getId());
		}
		if (request.status() != null) {
			inquiry.setStatus(request.status());
		}
		return view(inquiry, listing, true);
	}

	private InquiryView view(Inquiry i, Listing l, boolean staff) {
		AppUser customer = staff ? userRepository.findById(i.getCustomerUserId()).orElse(null) : null;
		return new InquiryView(i.getId(), l.getUuid(), l.getListingCode(), l.getTitle(), i.getCustomerUserId(),
				customer == null ? null : customer.getFullName(), customer == null ? null : customer.getPhone(),
				i.getMessage(), i.getStatus(), i.getAssignedToUserId(), i.getCreatedAt());
	}
}
