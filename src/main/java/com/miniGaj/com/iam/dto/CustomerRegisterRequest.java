package com.miniGaj.com.iam.dto;

import com.miniGaj.com.iam.enums.SignupChannel;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Public self-registration. Deliberately has no role / user-type fields. */
public record CustomerRegisterRequest(
		@Schema(example = "John") @NotBlank @Size(max = 100) String firstName,
		@Schema(example = "Doe") @Size(max = 100) String lastName,
		@Schema(example = "john@example.com") @NotBlank @Email @Size(max = 254) String email,
		@Schema(example = "+919999999999") @Pattern(regexp = "^\\+?[0-9 ()-]{7,20}$", message = "must be a phone number") String phone,
		@Schema(example = "StrongPassword@123") @NotBlank @Size(max = 128) String password,
		@Schema(description = "Must be true: the user accepts the current Terms and Privacy Policy")
		@NotNull @AssertTrue(message = "must be accepted") Boolean acceptTerms,
		@Schema(description = "Optional opt-in to offers and updates") Boolean marketingOptIn,
		@Schema(description = "WEB (default) or APP") SignupChannel channel,
		@Schema(description = "Optional referral code of a friend, or an agent code") @Size(max = 20) String referralCode) {
}
