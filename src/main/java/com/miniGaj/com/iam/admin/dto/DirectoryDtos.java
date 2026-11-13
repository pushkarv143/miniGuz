package com.miniGaj.com.iam.admin.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.miniGaj.com.iam.enums.UserType;

public final class DirectoryDtos {

	private DirectoryDtos() {
	}

	public record PersonName(Long id, String name, UserType userType) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record StaffMember(Long id, String name, String email, List<String> roles, Long teamId, Long branchId) {
	}
}
