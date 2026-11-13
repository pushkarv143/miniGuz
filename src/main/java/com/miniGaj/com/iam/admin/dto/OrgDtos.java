package com.miniGaj.com.iam.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Branches and teams - the units that BRANCH and TEAM permission scopes refer to. */
public final class OrgDtos {

	private OrgDtos() {
	}

	public record CreateBranchRequest(
			@NotBlank @Pattern(regexp = "^[A-Z0-9_-]{2,32}$") String code,
			@NotBlank @Size(max = 128) String name) {
	}

	public record CreateTeamRequest(@NotBlank @Size(max = 128) String name) {
	}

	public record BranchView(Long id, String code, String name, String status) {
	}

	public record TeamView(Long id, Long branchId, String name, String status) {
	}
}
