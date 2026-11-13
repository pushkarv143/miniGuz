package com.miniGaj.com.iam.enums;

/**
 * How much of a resource a permission covers. Ordered narrowest to widest,
 * so when several grants apply the widest one wins (see {@link #widest}).
 */
public enum PermissionScope {
	OWN, TEAM, BRANCH, ALL;

	public static PermissionScope widest(PermissionScope a, PermissionScope b) {
		if (a == null) return b;
		if (b == null) return a;
		return a.compareTo(b) >= 0 ? a : b;
	}
}
