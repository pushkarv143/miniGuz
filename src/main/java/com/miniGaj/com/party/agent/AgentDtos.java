package com.miniGaj.com.party.agent;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.miniGaj.com.common.Enum.Gender;
import com.miniGaj.com.common.Enum.MaritalStatus;
import com.miniGaj.com.party.dto.PartyDtos.AddressRequest;
import com.miniGaj.com.party.dto.PartyDtos.AddressResponse;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Requests and responses of the agent network and assisted customer onboarding. */
public final class AgentDtos {

	private static final String PHONE = "^\\+?[0-9 ()-]{7,20}$";

	private AgentDtos() {
	}

	public record CreateAgentRequest(
			@NotBlank @Size(max = 100) String firstName,
			@Size(max = 100) String lastName,
			@Schema(description = "The invitation to set a password goes here once the agent is approved")
			@NotBlank @Email @Size(max = 254) String email,
			@Pattern(regexp = PHONE, message = "must be a phone number") String phone,
			@Schema(description = "Agent above the new one; defaults to the caller when the caller is an agent")
			Long sponsorUserId,
			@Schema(description = "Defaults to the sponsor's (or the caller's) team") Long teamId,
			@DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal commissionRate,
			@Past LocalDate dateOfBirth,
			Gender gender,
			MaritalStatus maritalStatus,
			@Size(max = 100) String occupation,
			@Pattern(regexp = PHONE, message = "must be a phone number") String whatsappNo,
			@Pattern(regexp = PHONE, message = "must be a phone number") String alternateNo,
			@Schema(example = "en", description = "Default en")
			@Pattern(regexp = "^[a-z]{2}(-[A-Z]{2})?$", message = "must be a language code such as en or hi") String preferredLanguage,
			@Schema(description = "PLOT_LISTING (brings in land), PLOT_SELLING (brings in buyers) or BOTH")
			AgentProfile.AgentType agentType,
			@Schema(description = "Optional; saved as the agent's primary address") @Valid AddressRequest address) {
	}

	public record RejectAgentRequest(@NotBlank @Size(max = 500) String reason) {
	}

	/** Partial update: null fields are left as they are. */
	public record UpdateAgentRequest(
			@DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal commissionRate,
			@Schema(description = "ACTIVE or SUSPENDED") AgentProfile.Status status) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record SponsorRef(Long userId, String name, String agentCode) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record AgentView(
			Long userId,
			String agentCode,
			String firstName,
			String lastName,
			String email,
			String phone,
			AgentProfile.Status status,
			SponsorRef sponsor,
			int depth,
			long downlineCount,
			BigDecimal commissionRate,
			Long branchId,
			Long teamId,
			String rejectionReason,
			Instant approvedAt,
			Instant createdAt,
			LocalDate dateOfBirth,
			Gender gender,
			MaritalStatus maritalStatus,
			String occupation,
			String whatsappNo,
			String alternateNo,
			String preferredLanguage,
			AgentProfile.AgentType agentType,
			@Schema(description = "The primary address") AddressResponse address) {
	}

	public record OnboardCustomerRequest(
			@NotBlank @Size(max = 100) String firstName,
			@Size(max = 100) String lastName,
			@Schema(description = "Required: the customer signs in with an OTP to this number")
			@NotBlank @Pattern(regexp = PHONE, message = "must be a phone number") String phone,
			@Email @Size(max = 254) String email) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record OnboardedCustomer(Long userId, String firstName, String lastName, String phone, String email,
			Long onboardedByUserId) {
	}
}
