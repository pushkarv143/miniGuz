package com.miniGaj.com.party.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;
import com.miniGaj.com.party.dto.PartyDtos.AddressRequest;
import com.miniGaj.com.party.dto.PartyDtos.AddressResponse;
import com.miniGaj.com.party.dto.PartyDtos.ConsentRequest;
import com.miniGaj.com.party.dto.PartyDtos.ConsentStatus;
import com.miniGaj.com.party.dto.PartyDtos.ProfileResponse;
import com.miniGaj.com.party.dto.PartyDtos.ProfileUpdateRequest;
import com.miniGaj.com.party.referral.ReferralService;
import com.miniGaj.com.party.service.AddressService;
import com.miniGaj.com.party.service.ConsentService;
import com.miniGaj.com.party.service.CustomerProfileService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The signed-in customer's own profile, addresses and consents. Ids come from the token only. */
@RestController
@RequestMapping("/api/v1/me")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "My profile", description = "Personal details, preferences, addresses and consents of the signed-in customer")
public class MyProfileController {

	private final CustomerProfileService profileService;
	private final AddressService addressService;
	private final ConsentService consentService;
	private final ReferralService referralService;

	@Operation(summary = "My profile")
	@RequirePermission(PermissionCodes.PROFILE_VIEW_OWN)
	@GetMapping("/profile")
	public ApiResponse<ProfileResponse> profile(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller) {
		return ApiResponse.ok(profileService.myProfile(caller.userId()));
	}

	@Operation(summary = "Update my profile", description = "Replaces the personal details and preferences. "
			+ "Name and phone are changed on /api/v1/auth/me and /api/v1/auth/phone/*.")
	@RequirePermission(PermissionCodes.PROFILE_UPDATE_OWN)
	@PutMapping("/profile")
	public ApiResponse<ProfileResponse> updateProfile(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody ProfileUpdateRequest request) {
		return ApiResponse.ok("Profile updated", profileService.updateMyProfile(caller.userId(), request));
	}

	// --- Addresses -------------------------------------------------------

	@Operation(summary = "My addresses", description = "Primary first.")
	@RequirePermission(PermissionCodes.PROFILE_VIEW_OWN)
	@GetMapping("/addresses")
	public ApiResponse<List<AddressResponse>> addresses(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller) {
		return ApiResponse.ok(addressService.list(caller.userId()));
	}

	@Operation(summary = "Add an address", description = "The first address becomes primary automatically.")
	@RequirePermission(PermissionCodes.PROFILE_UPDATE_OWN)
	@PostMapping("/addresses")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AddressResponse> addAddress(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody AddressRequest request) {
		return ApiResponse.ok("Address added", addressService.add(caller.userId(), request));
	}

	@Operation(summary = "Update an address")
	@RequirePermission(PermissionCodes.PROFILE_UPDATE_OWN)
	@PutMapping("/addresses/{addressId}")
	public ApiResponse<AddressResponse> updateAddress(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long addressId, @Valid @RequestBody AddressRequest request) {
		return ApiResponse.ok("Address updated", addressService.update(caller.userId(), addressId, request));
	}

	@Operation(summary = "Delete an address", description = "If it was primary, the oldest remaining address becomes primary.")
	@RequirePermission(PermissionCodes.PROFILE_UPDATE_OWN)
	@DeleteMapping("/addresses/{addressId}")
	public ApiResponse<Void> deleteAddress(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long addressId) {
		addressService.delete(caller.userId(), addressId);
		return ApiResponse.message("Address deleted");
	}

	// --- Referral --------------------------------------------------------

	@Operation(summary = "My referral code", description = "Your personal invite code (created on first use) and the "
			+ "friends who joined with it.")
	@RequirePermission(PermissionCodes.PROFILE_VIEW_OWN)
	@GetMapping("/referral")
	public ApiResponse<ReferralService.ReferralSummary> referral(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller) {
		return ApiResponse.ok(referralService.mine(caller.userId()));
	}

	// --- Consents --------------------------------------------------------

	@Operation(summary = "My consents", description = "Current decision per type; upToDate=false means the user must "
			+ "accept the current version of that document again.")
	@RequirePermission(PermissionCodes.PROFILE_VIEW_OWN)
	@GetMapping("/consents")
	public ApiResponse<List<ConsentStatus>> consents(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller) {
		return ApiResponse.ok(consentService.current(caller.userId()));
	}

	@Operation(summary = "Record a consent decision", description = "Accept the current Terms / Privacy version, or opt "
			+ "in / out of marketing. Terms and Privacy cannot be withdrawn without closing the account.")
	@RequirePermission(PermissionCodes.PROFILE_UPDATE_OWN)
	@PostMapping("/consents")
	public ApiResponse<List<ConsentStatus>> decide(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody ConsentRequest request) {
		return ApiResponse.ok("Saved", consentService.decide(caller.userId(), request.type(), request.granted()));
	}
}
