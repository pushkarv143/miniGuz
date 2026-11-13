package com.miniGaj.com.party.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.PhoneAuthProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.event.CustomerRegistered;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.PhoneNumbers;
import com.miniGaj.com.iam.security.ResourceRef;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.party.PartyEnums.ConsentType;
import com.miniGaj.com.party.dto.PartyDtos.CustomerDetailsResponse;
import com.miniGaj.com.party.dto.PartyDtos.ProfileResponse;
import com.miniGaj.com.party.dto.PartyDtos.ProfileUpdateRequest;
import com.miniGaj.com.party.entity.CustomerProfile;
import com.miniGaj.com.party.referral.ReferralService;
import com.miniGaj.com.party.repository.CustomerProfileRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CustomerProfileService {

	private final CustomerProfileRepository profileRepository;
	private final AppUserRepository userRepository;
	private final ConsentService consentService;
	private final AddressService addressService;
	private final ReferralService referralService;
	private final AuthorizationService authorizationService;
	private final AuditService auditService;
	private final PhoneAuthProperties phoneProperties;

	/** Every sign-up path ends here (same transaction): profile + consent records. */
	@EventListener
	@Transactional
	public void onCustomerRegistered(CustomerRegistered event) {
		CustomerProfile profile = profileRepository.findById(event.userId())
				.orElseGet(() -> CustomerProfile.emptyFor(event.userId()));
		profile.setSignupChannel(event.channel());
		profile.setOnboardedByUserId(event.onboardedByUserId());
		ReferralService.Applied applied = referralService.apply(event.userId(), event.referralCode());
		if (profile.getOnboardedByUserId() == null && applied.onboardedByAgentId() != null) {
			profile.setOnboardedByUserId(applied.onboardedByAgentId()); // signed up with an agent's code
		}
		profileRepository.save(profile);
		if (event.acceptedTerms()) {
			consentService.record(event.userId(), ConsentType.TERMS, true, event.ipAddress());
			consentService.record(event.userId(), ConsentType.PRIVACY, true, event.ipAddress());
		}
		if (event.marketingOptIn()) {
			consentService.record(event.userId(), ConsentType.MARKETING, true, event.ipAddress());
		}
	}

	// ------------------------------------------------------------------
	// The customer's own profile
	// ------------------------------------------------------------------

	@Transactional(readOnly = true)
	public ProfileResponse myProfile(Long userId) {
		AppUser user = loadCustomer(userId);
		return toResponse(user, profileRepository.findById(userId).orElseGet(() -> CustomerProfile.emptyFor(userId)));
	}

	@Transactional
	public ProfileResponse updateMyProfile(Long userId, ProfileUpdateRequest request) {
		AppUser user = loadCustomer(userId);
		if (request.budgetMin() != null && request.budgetMax() != null
				&& request.budgetMin().compareTo(request.budgetMax()) > 0) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "budgetMin must not exceed budgetMax",
					List.of(Map.of("field", "budgetMin", "message", "must not exceed budgetMax")));
		}
		CustomerProfile profile = profileRepository.findById(userId)
				.orElseGet(() -> CustomerProfile.emptyFor(userId));
		Map<String, Object> before = auditValues(profile);

		profile.setDateOfBirth(request.dateOfBirth());
		profile.setGender(request.gender());
		profile.setMaritalStatus(request.maritalStatus());
		profile.setOccupation(blankToNull(request.occupation()));
		profile.setWhatsappNo(phoneOrNull(request.whatsappNo(), "whatsappNo"));
		profile.setAlternateNo(phoneOrNull(request.alternateNo(), "alternateNo"));
		profile.setPreferredLanguage(request.preferredLanguage() == null ? "en" : request.preferredLanguage());
		profile.setIntent(request.intent());
		profile.setBudgetMin(request.budgetMin());
		profile.setBudgetMax(request.budgetMax());
		profile.setInvestmentCategories(request.investmentCategories() == null ? new ArrayList<>()
				: new ArrayList<>(request.investmentCategories().stream().distinct().map(Enum::name).toList()));
		profile.setPreferredMarkets(request.preferredMarkets() == null ? new ArrayList<>()
				: new ArrayList<>(request.preferredMarkets().stream().map(m -> m.trim().toUpperCase()).distinct().toList()));
		profile = profileRepository.saveAndFlush(profile);

		Map<String, Object> after = auditValues(profile);
		List<String> changed = after.keySet().stream().filter(k -> !Objects.equals(before.get(k), after.get(k))).toList();
		if (!changed.isEmpty()) {
			// Personal data stays out of the audit log: record which fields changed, not their values.
			auditService.record(userId, AuditAction.PROFILE_UPDATED, "CUSTOMER_PROFILE", userId, null,
					Map.of("changedFields", changed));
		}
		return toResponse(user, profile);
	}

	// ------------------------------------------------------------------
	// Back office
	// ------------------------------------------------------------------

	/**
	 * A customer as seen by an employee. CUSTOMER_VIEW scope: OWN = customers the
	 * employee onboarded, TEAM / BRANCH = onboarded by that team / branch, ALL = any.
	 */
	@Transactional(readOnly = true)
	public CustomerDetailsResponse customerDetails(Long customerId) {
		AppUser customer = loadCustomer(customerId);
		CustomerProfile profile = profileRepository.findById(customerId)
				.orElseGet(() -> CustomerProfile.emptyFor(customerId));
		authorizationService.requireAccess(PermissionCodes.CUSTOMER_VIEW, resourceRef(profile));
		return new CustomerDetailsResponse(toResponse(customer, profile), addressService.list(customerId),
				consentService.current(customerId));
	}

	private ResourceRef resourceRef(CustomerProfile profile) {
		Long onboardedBy = profile.getOnboardedByUserId();
		if (onboardedBy == null) {
			return ResourceRef.ownedBy(null); // self sign-up: only ALL scope reaches it
		}
		AppUser employee = userRepository.findById(onboardedBy).orElse(null);
		Long teamId = employee == null || employee.getTeam() == null ? null : employee.getTeam().getId();
		Long branchId = employee == null || employee.getBranch() == null ? null : employee.getBranch().getId();
		return new ResourceRef(onboardedBy, teamId, branchId);
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private AppUser loadCustomer(Long userId) {
		return userRepository.findById(userId)
				.filter(u -> u.getUserType() == UserType.CUSTOMER && u.getStatus() != UserStatus.DELETED)
				.orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
	}

	private static ProfileResponse toResponse(AppUser user, CustomerProfile p) {
		return new ProfileResponse(user.getId(), user.getFirstName(), user.getLastName(), user.getEmail(),
				user.isEmailVerified(), user.getPhone(), user.isPhoneVerified(), p.getDateOfBirth(), p.getGender(),
				p.getMaritalStatus(), p.getOccupation(), p.getWhatsappNo(), p.getAlternateNo(), p.getPreferredLanguage(),
				p.getIntent(), p.getSignupChannel(), p.getBudgetMin(), p.getBudgetMax(),
				List.copyOf(p.getInvestmentCategories()), List.copyOf(p.getPreferredMarkets()), p.getUpdatedAt());
	}

	/** Comparable snapshot of the editable fields (only used to detect changes). */
	private static Map<String, Object> auditValues(CustomerProfile p) {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("dateOfBirth", p.getDateOfBirth());
		values.put("gender", p.getGender());
		values.put("maritalStatus", p.getMaritalStatus());
		values.put("occupation", p.getOccupation());
		values.put("whatsappNo", p.getWhatsappNo());
		values.put("alternateNo", p.getAlternateNo());
		values.put("preferredLanguage", p.getPreferredLanguage());
		values.put("intent", p.getIntent());
		values.put("budgetMin", plain(p.getBudgetMin()));
		values.put("budgetMax", plain(p.getBudgetMax()));
		values.put("investmentCategories", List.copyOf(p.getInvestmentCategories()));
		values.put("preferredMarkets", List.copyOf(p.getPreferredMarkets()));
		return values;
	}

	private static String plain(BigDecimal value) {
		return value == null ? "" : value.stripTrailingZeros().toPlainString();
	}

	private String phoneOrNull(String raw, String field) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		return PhoneNumbers.normalize(raw, phoneProperties.defaultCountryCode())
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Invalid phone number",
						List.of(Map.of("field", field, "message", "is not a valid phone number"))));
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
