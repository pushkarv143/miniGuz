package com.miniGaj.com.party.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.miniGaj.com.common.Enum.Gender;
import com.miniGaj.com.common.Enum.MaritalStatus;
import com.miniGaj.com.common.Enum.PlotType;
import com.miniGaj.com.iam.enums.SignupChannel;
import com.miniGaj.com.party.PartyEnums.AddressType;
import com.miniGaj.com.party.PartyEnums.ConsentType;
import com.miniGaj.com.party.PartyEnums.CustomerIntent;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** Requests and responses of the customer profile APIs. */
public final class PartyDtos {

	private static final String PHONE = "^\\+?[0-9 ()-]{7,20}$";

	private PartyDtos() {
	}

	// --- Profile ---------------------------------------------------------

	/** Full replacement of the editable profile fields (name and phone are on /auth/me). */
	public record ProfileUpdateRequest(
			@Past LocalDate dateOfBirth,
			Gender gender,
			MaritalStatus maritalStatus,
			@Size(max = 100) String occupation,
			@Pattern(regexp = PHONE, message = "must be a phone number") String whatsappNo,
			@Pattern(regexp = PHONE, message = "must be a phone number") String alternateNo,
			@Schema(example = "hi", description = "ISO 639-1 language, optionally with region (en, hi, en-IN)")
			@Pattern(regexp = "^[a-z]{2}(-[A-Z]{2})?$", message = "must be a language code such as en or hi") String preferredLanguage,
			CustomerIntent intent,
			@PositiveOrZero BigDecimal budgetMin,
			@PositiveOrZero BigDecimal budgetMax,
			@Size(max = 4) List<@NotNull PlotType> investmentCategories,
			@Size(max = 10) List<@NotBlank @Size(max = 50) String> preferredMarkets) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record ProfileResponse(
			Long userId,
			String firstName,
			String lastName,
			String email,
			boolean emailVerified,
			String phone,
			boolean phoneVerified,
			LocalDate dateOfBirth,
			Gender gender,
			MaritalStatus maritalStatus,
			String occupation,
			String whatsappNo,
			String alternateNo,
			String preferredLanguage,
			CustomerIntent intent,
			SignupChannel signupChannel,
			BigDecimal budgetMin,
			BigDecimal budgetMax,
			List<String> investmentCategories,
			List<String> preferredMarkets,
			Instant updatedAt) {
	}

	// --- Addresses -------------------------------------------------------

	public record AddressRequest(
			@NotNull AddressType type,
			@NotBlank @Size(max = 200) String line1,
			@Size(max = 200) String line2,
			@Size(max = 100) String village,
			@Size(max = 100) String tehsil,
			@Size(max = 100) String city,
			@Size(max = 100) String district,
			@NotBlank @Size(max = 100) String state,
			@Schema(example = "IN", description = "ISO 3166-1 alpha-2, default IN")
			@Pattern(regexp = "^[A-Z]{2}$", message = "must be a 2-letter country code") String country,
			@Schema(example = "302001") @Size(max = 10) String postalCode,
			@Size(max = 200) String landmark,
			@DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
			@DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
			@Schema(description = "Make this the primary address (the first address always is)") Boolean primary) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record AddressResponse(
			Long id,
			AddressType type,
			String line1,
			String line2,
			String village,
			String tehsil,
			String city,
			String district,
			String state,
			String country,
			String postalCode,
			String landmark,
			BigDecimal latitude,
			BigDecimal longitude,
			boolean primary,
			Instant updatedAt) {
	}

	// --- Consents --------------------------------------------------------

	public record ConsentRequest(@NotNull ConsentType type, @NotNull Boolean granted) {
	}

	/**
	 * Current state of one consent. {@code upToDate} is false when the user accepted
	 * an older version of the document (or never decided) and must be asked again.
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record ConsentStatus(ConsentType type, boolean granted, String acceptedVersion, String currentVersion,
			boolean upToDate, Instant decidedAt) {
	}

	// --- Back office -----------------------------------------------------

	public record CustomerDetailsResponse(ProfileResponse profile, List<AddressResponse> addresses,
			List<ConsentStatus> consents) {
	}

	/** One row of the staff customer directory. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record CustomerSummary(Long userId, String firstName, String lastName, String email, String phone,
			boolean phoneVerified, String status, SignupChannel signupChannel, Long onboardedByUserId, Instant createdAt) {
	}
}
