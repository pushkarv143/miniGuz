package com.miniGaj.com.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AcceptInvitationRequest(
		@NotBlank @Size(max = 256) String token,
		@NotBlank @Size(max = 128) String password) {
}
