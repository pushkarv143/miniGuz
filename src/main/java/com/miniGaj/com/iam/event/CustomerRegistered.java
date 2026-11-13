package com.miniGaj.com.iam.event;

import com.miniGaj.com.iam.enums.SignupChannel;

/**
 * Published (synchronously, inside the registration transaction) when a customer
 * account is created by any sign-up path. Other modules react to it - e.g. the
 * party module creates the profile, records consents and the referral - so IAM
 * never depends on them.
 *
 * @param onboardedByUserId employee/agent who created the account, null for self sign-up
 * @param referralCode      code typed at sign-up (customer referral or agent code), already validated
 * @param ipAddress         client address, for the consent record
 */
public record CustomerRegistered(Long userId, SignupChannel channel, Long onboardedByUserId, boolean acceptedTerms,
		boolean marketingOptIn, String referralCode, String ipAddress) {
}
