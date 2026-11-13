package com.miniGaj.com.iam.security;

/**
 * Names of seeded roles that the platform itself needs to find (bootstrap,
 * default customer role). Authorization decisions never check role names -
 * they go through permissions.
 */
public final class SystemRoles {

	private SystemRoles() {
	}

	public static final String SUPER_ADMIN = "SUPER_ADMIN";
	public static final String CUSTOMER = "CUSTOMER";
	public static final String SALES_AGENT = "SALES_AGENT";
}
