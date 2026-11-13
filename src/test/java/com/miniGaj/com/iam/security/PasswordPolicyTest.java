package com.miniGaj.com.iam.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.miniGaj.com.iam.support.TestProperties;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;

class PasswordPolicyTest {

	private final PasswordPolicy policy = new PasswordPolicy(TestProperties.defaults());

	@Test
	void acceptsStrongPassword() {
		assertThat(policy.violations("StrongPassword@123", "john@example.com")).isEmpty();
	}

	@Test
	void rejectsShortPassword() {
		assertThat(policy.violations("Ab1@xyz", null)).contains("Must be at least 10 characters");
	}

	@Test
	void requiresEachCharacterClass() {
		assertThat(policy.violations("alllowercase", null)).contains(
				"Must contain an uppercase letter", "Must contain a digit", "Must contain a special character");
		assertThat(policy.violations("ALLUPPERCASE1!", null)).contains("Must contain a lowercase letter");
	}

	@Test
	void rejectsCommonPassword() {
		assertThat(policy.violations("Password@123", null)).contains("Is too common");
	}

	@Test
	void rejectsPasswordContainingEmailLocalPart() {
		assertThat(policy.violations("Rahul.Sharma#2024", "rahul.sharma@company.com"))
				.contains("Must not contain your email address");
	}

	@Test
	void validateThrowsWeakPasswordWithAllViolations() {
		assertThatThrownBy(() -> policy.validate("weak", null))
				.isInstanceOf(ApiException.class)
				.satisfies(e -> {
					ApiException api = (ApiException) e;
					assertThat(api.getErrorCode()).isEqualTo(ErrorCode.WEAK_PASSWORD);
					assertThat((List<?>) api.getDetails()).hasSizeGreaterThan(1);
				});
	}
}
