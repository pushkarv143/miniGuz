package com.miniGaj.com.property.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.CurrentUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.property.domain.Plot;
import com.miniGaj.com.property.domain.PlotRepository;

import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;

/**
 * Who may do what to a plot. Always decided from the plot as stored (owner,
 * registering agent, team, branch) - never from ids in the request.
 * <ul>
 * <li>PROPERTY_UPDATE: owner and the agent who registered it (OWN), their team /
 * branch, or everyone (ALL) - edit, documents, submit, withdraw;</li>
 * <li>PROPERTY_IMAGE_UPLOAD: same reach, photos and videos;</li>
 * <li>PROPERTY_APPROVE: reviewers - documents review, checks, approve / reject.
 * Never on a plot they own or registered (maker-checker).</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class PlotAccess {

	private final PlotRepository plotRepository;
	private final AuthorizationService authorizationService;

	public Plot load(UUID plotId) {
		return plotRepository.findByUuid(plotId).orElseThrow(PlotAccess::notFound);
	}

	public Plot loadForUpdate(UUID plotId) {
		return plotRepository.findByUuidForUpdate(plotId).orElseThrow(PlotAccess::notFound);
	}

	/** @throws org.springframework.security.authorization.AuthorizationDeniedException 403 */
	public AccessScope require(String permission, Plot plot) {
		return authorizationService.requireScope(permission, plot::isReachedBy, "plot " + plot.getPlotCode());
	}

	/** Reviewer access: PROPERTY_APPROVE reaching the plot, and not the owner / registering agent. */
	public void requireReviewer(Plot plot) {
		require(PermissionCodes.PROPERTY_APPROVE, plot);
		if (plot.isInterestedParty(callerId())) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "You cannot review a plot you own or registered");
		}
	}

	/** Read access: anyone who may manage the plot, or review it. */
	public void requireRead(Plot plot) {
		Long caller = callerId();
		boolean reviewer = authorizationService.scopeOf(caller, PermissionCodes.PROPERTY_APPROVE)
				.map(plot::isReachedBy).orElse(false);
		if (!reviewer) {
			require(PermissionCodes.PROPERTY_UPDATE, plot);
		}
	}

	public boolean isReviewer(Plot plot) {
		return authorizationService.scopeOf(callerId(), PermissionCodes.PROPERTY_APPROVE).map(plot::isReachedBy)
				.orElse(false) && !plot.isInterestedParty(callerId());
	}

	/** Restricts a plot query to what {@code permission}'s scope reaches. */
	public Specification<Plot> scopeFilter(String permission) {
		AccessScope scope = authorizationService.listScope(permission);
		return (root, query, cb) -> {
			if (scope.scope() == com.miniGaj.com.iam.enums.PermissionScope.ALL) {
				return cb.conjunction();
			}
			List<Predicate> reach = new ArrayList<>();
			reach.add(cb.equal(root.get("ownerUserId"), scope.userId()));
			reach.add(cb.equal(root.get("registeredByUserId"), scope.userId()));
			switch (scope.scope()) {
				case TEAM -> {
					if (scope.teamId() != null) {
						reach.add(cb.equal(root.get("teamId"), scope.teamId()));
					}
				}
				case BRANCH -> {
					if (scope.branchId() != null) {
						reach.add(cb.equal(root.get("branchId"), scope.branchId()));
					}
				}
				default -> {
				}
			}
			return cb.or(reach.toArray(Predicate[]::new));
		};
	}

	public static Long callerId() {
		return CurrentUser.get().map(AuthenticatedUser::userId).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED));
	}

	static ApiException notFound() {
		return new ApiException(ErrorCode.NOT_FOUND, "Plot not found");
	}
}
