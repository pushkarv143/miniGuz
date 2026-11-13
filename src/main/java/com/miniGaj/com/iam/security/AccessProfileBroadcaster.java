package com.miniGaj.com.iam.security;

/**
 * Tells the other application instances to drop cached access profiles. Only
 * present when instances share a message bus (Redis); a single instance needs none.
 */
public interface AccessProfileBroadcaster {

	/** Message meaning "every profile". */
	String ALL = "*";

	/** @param what a user id, or {@link #ALL} */
	void publish(String what);
}
