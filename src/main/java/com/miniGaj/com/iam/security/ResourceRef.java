package com.miniGaj.com.iam.security;

/**
 * The ownership facts of one record (a lead, booking, property...) that scope
 * checks need. Always built from the record as loaded on the server - never
 * from ids the client sent.
 *
 * @param ownerUserId user the record belongs to / is assigned to (OWN)
 * @param teamId      team the record belongs to (TEAM), may be null
 * @param branchId    branch the record belongs to (BRANCH), may be null
 */
public record ResourceRef(Long ownerUserId, Long teamId, Long branchId) {

	public static ResourceRef ownedBy(Long ownerUserId) {
		return new ResourceRef(ownerUserId, null, null);
	}
}
