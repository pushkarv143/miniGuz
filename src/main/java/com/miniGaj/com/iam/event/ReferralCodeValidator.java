package com.miniGaj.com.iam.event;

/**
 * Checks a referral / agent code before an account is created, so an unknown code
 * fails the sign-up cleanly (400) instead of half-creating the account. Implemented
 * by the module that owns referrals; IAM only knows this interface.
 */
public interface ReferralCodeValidator {

	/**
	 * @param code trimmed, non-blank
	 * @throws com.miniGaj.com.iam.exception.ApiException VALIDATION_FAILED for an unknown or exhausted code
	 */
	void validate(String code);
}
