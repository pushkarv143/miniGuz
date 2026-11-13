package com.miniGaj.com.iam.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EmailRequest(@Schema(example = "john@example.com") @NotBlank @Email @Size(max = 254) String email) {
}
