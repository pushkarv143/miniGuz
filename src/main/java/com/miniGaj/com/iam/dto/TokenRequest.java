package com.miniGaj.com.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A single-use token taken from an emailed link. */
public record TokenRequest(@NotBlank @Size(max = 256) String token) {
}
