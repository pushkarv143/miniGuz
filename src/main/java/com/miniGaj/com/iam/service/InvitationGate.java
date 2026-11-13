package com.miniGaj.com.iam.service;

import java.util.Optional;

/**
 * Lets other modules hold back an invitation without iam depending on them: a
 * back-office user created by another module (e.g. an agent waiting for
 * approval) must not be able to activate the account until that module allows it.
 */
public interface InvitationGate {

	/** Why this user may not be invited or activate the account yet; empty when allowed. */
	Optional<String> blockReason(Long userId);
}
