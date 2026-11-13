package com.miniGaj.com.party.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.party.dto.PartyDtos.CustomerSummary;
import com.miniGaj.com.party.entity.CustomerProfile;
import com.miniGaj.com.party.repository.CustomerProfileRepository;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;

/**
 * The customer list staff search from the office (to register a plot, book a unit or log a
 * lead for someone). Same reach as {@code GET /admin/customers/{id}}: OWN = customers I
 * onboarded, TEAM / BRANCH = onboarded by my team / branch, ALL = everyone.
 */
@Service
@RequiredArgsConstructor
public class CustomerDirectoryService {

	private final AppUserRepository userRepository;
	private final CustomerProfileRepository profileRepository;
	private final AuthorizationService authorizationService;

	@Transactional(readOnly = true)
	public PageResponse<CustomerSummary> search(String search, Pageable pageable) {
		AccessScope scope = authorizationService.listScope(PermissionCodes.CUSTOMER_VIEW);
		Specification<AppUser> spec = (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			where.add(cb.equal(root.get("userType"), UserType.CUSTOMER));
			where.add(cb.isNull(root.get("deletedAt")));
			if (search != null && !search.isBlank()) {
				String like = "%" + search.trim().toLowerCase().replace("%", "\\%").replace("_", "\\_") + "%";
				String digits = search.replaceAll("[^0-9]", "");
				List<Predicate> any = new ArrayList<>(List.of(
						cb.like(cb.lower(root.get("firstName")), like, '\\'),
						cb.like(cb.lower(root.get("lastName")), like, '\\'),
						cb.like(cb.lower(root.get("email")), like, '\\')));
				if (digits.length() >= 4) {
					any.add(cb.like(root.get("phone"), "%" + digits + "%"));
				}
				where.add(cb.or(any.toArray(Predicate[]::new)));
			}
			if (scope.scope() != PermissionScope.ALL) {
				where.add(root.get("id").in(onboardedWithin(scope, query, cb)));
			}
			return cb.and(where.toArray(Predicate[]::new));
		};
		Page<AppUser> page = userRepository.findAll(spec, pageable);
		Map<Long, CustomerProfile> profiles = profileRepository
				.findAllById(page.getContent().stream().map(AppUser::getId).toList()).stream()
				.collect(Collectors.toMap(CustomerProfile::getUserId, Function.identity()));
		return PageResponse.of(page, u -> {
			CustomerProfile p = profiles.get(u.getId());
			return new CustomerSummary(u.getId(), u.getFirstName(), u.getLastName(), u.getEmail(), u.getPhone(),
					u.getPhoneVerifiedAt() != null, u.getStatus().name(), p == null ? null : p.getSignupChannel(),
					p == null ? null : p.getOnboardedByUserId(), u.getCreatedAt());
		});
	}

	/** Customers onboarded by me, or by a colleague in my team / branch when the scope allows it. */
	private static Subquery<Long> onboardedWithin(AccessScope scope, CriteriaQuery<?> query, CriteriaBuilder cb) {
		Subquery<Long> customers = query.subquery(Long.class);
		Root<CustomerProfile> profile = customers.from(CustomerProfile.class);
		List<Predicate> by = new ArrayList<>();
		by.add(cb.equal(profile.get("onboardedByUserId"), scope.userId()));
		if (scope.scope().compareTo(PermissionScope.TEAM) >= 0 && scope.teamId() != null) {
			by.add(profile.get("onboardedByUserId").in(staff(query, cb, "team", scope.teamId())));
		}
		if (scope.scope().compareTo(PermissionScope.BRANCH) >= 0 && scope.branchId() != null) {
			by.add(profile.get("onboardedByUserId").in(staff(query, cb, "branch", scope.branchId())));
		}
		return customers.select(profile.get("userId")).where(cb.or(by.toArray(Predicate[]::new)));
	}

	private static Subquery<Long> staff(CriteriaQuery<?> query, CriteriaBuilder cb, String unit, Long unitId) {
		Subquery<Long> ids = query.subquery(Long.class);
		Root<AppUser> user = ids.from(AppUser.class);
		return ids.select(user.get("id")).where(cb.equal(user.get(unit).get("id"), unitId));
	}
}
