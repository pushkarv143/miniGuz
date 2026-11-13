package com.miniGaj.com.party;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Tunables of the party module, bound from {@code party.*}. */
@ConfigurationProperties(prefix = "party")
public record PartyProperties(
		@DefaultValue Consent consent,
		@DefaultValue("10") int maxAddressesPerUser) {

	/**
	 * Versions of the legal documents users accept now. Bump a version when the
	 * document changes: users whose accepted version differs are asked again.
	 */
	public record Consent(
			@DefaultValue("2026-10-21") String termsVersion,
			@DefaultValue("2026-10-21") String privacyVersion,
			@DefaultValue("2026-10-21") String marketingVersion) {
	}
}
