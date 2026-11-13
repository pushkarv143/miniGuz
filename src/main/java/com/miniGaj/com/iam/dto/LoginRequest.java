package com.miniGaj.com.iam.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
		@Schema(example = "john@example.com") @NotBlank @Email @Size(max = 254) String email,
		@Schema(example = "StrongPassword@123") @NotBlank @Size(max = 128) String password,
		@Schema(description = "Stable client-generated device identifier (optional)") @Size(max = 128) String deviceId,
		@Schema(example = "John's laptop") @Size(max = 255) String deviceName) {
}
