package com.miniGaj.com.iam.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** Password strength rules. Lengths are configurable via {@code iam.password.*}. */
@Component
@RequiredArgsConstructor
public class PasswordPolicy {

	private static final Set<String> COMMON_PASSWORDS = Set.of(
			"password", "password1", "password123", "password@123", "passw0rd",
			"qwerty123", "qwertyuiop", "1234567890", "12345678910", "iloveyou123",
			"admin12345", "admin@1234", "welcome123", "welcome@123", "letmein123");

	private final IamProperties properties;

	/** @throws ApiException WEAK_PASSWORD listing every rule that failed */
	public void validate(String password, String email) {
		List<String> violations = violations(password, email);
		if (!violations.isEmpty()) {
			throw new ApiException(ErrorCode.WEAK_PASSWORD, ErrorCode.WEAK_PASSWORD.getDefaultMessage(), violations);
		}
	}

	public List<String> violations(String password, String email) {
		IamProperties.Password rules = properties.password();
		List<String> violations = new ArrayList<>();
		if (password == null || password.isEmpty()) {
			violations.add("Password is required");
			return violations;
		}
		if (password.length() < rules.minLength()) {
			violations.add("Must be at least " + rules.minLength() + " characters");
		}
		if (password.length() > rules.maxLength()) {
			violations.add("Must be at most " + rules.maxLength() + " characters");
		}
		if (password.chars().noneMatch(Character::isUpperCase)) {
			violations.add("Must contain an uppercase letter");
		}
		if (password.chars().noneMatch(Character::isLowerCase)) {
			violations.add("Must contain a lowercase letter");
		}
		if (password.chars().noneMatch(Character::isDigit)) {
			violations.add("Must contain a digit");
		}
		if (password.chars().allMatch(Character::isLetterOrDigit)) {
			violations.add("Must contain a special character");
		}
		String lower = password.toLowerCase(Locale.ROOT);
		if (COMMON_PASSWORDS.contains(lower)) {
			violations.add("Is too common");
		}
		if (email != null) {
			String localPart = email.split("@", 2)[0].toLowerCase(Locale.ROOT);
			if (localPart.length() >= 3 && lower.contains(localPart)) {
				violations.add("Must not contain your email address");
			}
		}
		return violations;
	}
}
