package com.miniGaj.com.iam.security;

import java.util.UUID;

import com.miniGaj.com.iam.enums.UserType;

/**
 * The caller of the current request, resolved server-side from a validated
 * access token plus a live session/user check. Inject with
 * {@code @AuthenticationPrincipal AuthenticatedUser}. Never trust a user id
 * sent by the client instead of this.
 */
public record AuthenticatedUser(Long userId, UserType userType, UUID sessionId, String email,
		boolean forcePasswordChange) {
}
