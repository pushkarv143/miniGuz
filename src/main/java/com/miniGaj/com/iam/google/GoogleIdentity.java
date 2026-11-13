package com.miniGaj.com.iam.google;

/**
 * A Google user whose ID token was fully verified (signature, issuer, audience,
 * expiry, nonce) and whose email Google reports as verified.
 *
 * @param subject Google's stable user id ("sub") - the identity key, never the email
 */
public record GoogleIdentity(String subject, String email, String givenName, String familyName) {
}
