package com.miniGaj.com.iam.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** What a user may change about themselves. Email, type, status and access are not here on purpose. */
public record UpdateProfileRequest(
		@Schema(example = "John") @NotBlank @Size(max = 100) String firstName,
		@Schema(example = "Doe") @Size(max = 100) String lastName,
		@Schema(example = "+919999999999") @Pattern(regexp = "^\\+?[0-9 ()-]{7,20}$", message = "must be a phone number") String phone) {
}
