package com.miniGaj.com.iam.admin.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.admin.dto.DirectoryDtos.PersonName;
import com.miniGaj.com.iam.admin.dto.DirectoryDtos.StaffMember;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;
import com.miniGaj.com.iam.security.AccessProfile;
import com.miniGaj.com.iam.security.AccessProfileService;
import com.miniGaj.com.iam.security.CurrentUser;
import com.miniGaj.com.iam.security.PermissionCodes;

import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;

/**
 * Names behind the user ids the business APIs return, and the staff pickers of the office
 * screens (assign a lead, choose an inspector). Deliberately thin: name, roles, team.
 */
@Service
@RequiredArgsConstructor
public class DirectoryService {

	private static final int MAX_IDS = 100;
	private static final int MAX_STAFF = 50;
	/** Staff who already see customer-linked records may see the customer's name. */
	private static final List<String> CUSTOMER_NAME_READERS = List.of(PermissionCodes.CUSTOMER_VIEW,
			PermissionCodes.LEAD_VIEW, PermissionCodes.BOOKING_VIEW, PermissionCodes.PROPERTY_APPROVE,
			PermissionCodes.PAYMENT_VIEW, PermissionCodes.CARE_VIEW, PermissionCodes.COMMISSION_VIEW);

	private final AppUserRepository userRepository;
	private final UserRoleRepository userRoleRepository;
	private final AccessProfileService accessProfileService;

	@Transactional(readOnly = true)
	public List<PersonName> names(Collection<Long> ids) {
		if (ids.size() > MAX_IDS) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "At most " + MAX_IDS + " ids per request");
		}
		AccessProfile caller = accessProfileService.get(CurrentUser.get().orElseThrow().userId());
		boolean customers = CUSTOMER_NAME_READERS.stream().anyMatch(caller::has);
		return userRepository.findAllById(ids).stream()
				.filter(u -> u.getUserType() == UserType.BACK_OFFICE || (customers && u.getUserType() == UserType.CUSTOMER))
				.map(u -> new PersonName(u.getId(), u.getFullName(), u.getUserType()))
				.toList();
	}

	/** Active employees, optionally only those holding {@code permission} (e.g. CARE_INSPECT for inspectors). */
	@Transactional(readOnly = true)
	public List<StaffMember> staff(String search, String permission) {
		Specification<AppUser> spec = (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			where.add(cb.equal(root.get("userType"), UserType.BACK_OFFICE));
			where.add(cb.equal(root.get("status"), UserStatus.ACTIVE));
			if (search != null && !search.isBlank()) {
				String like = "%" + search.trim().toLowerCase().replace("%", "\\%").replace("_", "\\_") + "%";
				where.add(cb.or(cb.like(cb.lower(root.get("firstName")), like, '\\'),
						cb.like(cb.lower(root.get("lastName")), like, '\\'),
						cb.like(cb.lower(root.get("email")), like, '\\')));
			}
			return cb.and(where.toArray(Predicate[]::new));
		};
		// Permissions are resolved per user (cached), so read a bounded batch and filter it.
		List<AppUser> users = userRepository.findAll(spec, PageRequest.of(0, MAX_STAFF * 4, Sort.by("firstName")))
				.getContent().stream()
				.filter(u -> permission == null || permission.isBlank() || accessProfileService.get(u.getId()).has(permission))
				.limit(MAX_STAFF)
				.toList();
		Map<Long, List<String>> roles = userRoleRepository.findByUserIdsWithRole(users.stream().map(AppUser::getId).toList())
				.stream().collect(Collectors.groupingBy(ur -> ur.getUser().getId(),
						Collectors.mapping(ur -> ur.getRole().getName(), Collectors.toList())));
		return users.stream().map(u -> new StaffMember(u.getId(), u.getFullName(), u.getEmail(),
				roles.getOrDefault(u.getId(), List.of()), u.getTeam() == null ? null : u.getTeam().getId(),
				u.getBranch() == null ? null : u.getBranch().getId())).toList();
	}
}
