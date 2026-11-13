package com.miniGaj.com.iam.security;

/**
 * Permission codes referenced from code (e.g. endpoint requirements).
 * The database stays the source of truth; these must match the seeded codes
 * in db/migration/V2__iam_seed_roles_permissions.sql.
 */
public final class PermissionCodes {

	private PermissionCodes() {
	}

	// User management
	public static final String USER_VIEW = "USER_VIEW";
	public static final String USER_CREATE = "USER_CREATE";
	public static final String USER_UPDATE = "USER_UPDATE";
	public static final String USER_DELETE = "USER_DELETE";
	public static final String USER_ROLE_ASSIGN = "USER_ROLE_ASSIGN";
	public static final String USER_PERMISSION_ASSIGN = "USER_PERMISSION_ASSIGN";
	public static final String USER_PRIVILEGED_MANAGE = "USER_PRIVILEGED_MANAGE";
	public static final String USER_SESSION_VIEW = "USER_SESSION_VIEW";
	public static final String USER_SESSION_REVOKE = "USER_SESSION_REVOKE";

	// Roles & permissions
	public static final String ROLE_VIEW = "ROLE_VIEW";
	public static final String ROLE_CREATE = "ROLE_CREATE";
	public static final String ROLE_UPDATE = "ROLE_UPDATE";
	public static final String ROLE_DELETE = "ROLE_DELETE";
	public static final String PERMISSION_VIEW = "PERMISSION_VIEW";
	public static final String PERMISSION_CREATE = "PERMISSION_CREATE";
	public static final String PERMISSION_UPDATE = "PERMISSION_UPDATE";

	// Properties
	public static final String PROPERTY_VIEW = "PROPERTY_VIEW";
	public static final String PROPERTY_SEARCH = "PROPERTY_SEARCH";
	public static final String PROPERTY_CREATE = "PROPERTY_CREATE";
	public static final String PROPERTY_UPDATE = "PROPERTY_UPDATE";
	public static final String PROPERTY_DELETE = "PROPERTY_DELETE";
	public static final String PROPERTY_APPROVE = "PROPERTY_APPROVE";
	public static final String PROPERTY_IMAGE_UPLOAD = "PROPERTY_IMAGE_UPLOAD";
	public static final String PROPERTY_FAVORITE = "PROPERTY_FAVORITE";
	public static final String PROPERTY_INQUIRY_CREATE = "PROPERTY_INQUIRY_CREATE";
	public static final String PROPERTY_INQUIRY_VIEW_OWN = "PROPERTY_INQUIRY_VIEW_OWN";

	// Leads
	public static final String LEAD_VIEW = "LEAD_VIEW";
	public static final String LEAD_CREATE = "LEAD_CREATE";
	public static final String LEAD_UPDATE = "LEAD_UPDATE";
	public static final String LEAD_ASSIGN = "LEAD_ASSIGN";
	public static final String LEAD_DELETE = "LEAD_DELETE";

	// Customers
	public static final String CUSTOMER_VIEW = "CUSTOMER_VIEW";
	public static final String CUSTOMER_UPDATE = "CUSTOMER_UPDATE";
	public static final String CUSTOMER_CREATE = "CUSTOMER_CREATE";

	// Property care (OWN = own contracts / assigned inspections), rewards, portfolio
	public static final String CARE_REQUEST = "CARE_REQUEST";
	public static final String CARE_VIEW = "CARE_VIEW";
	public static final String CARE_MANAGE = "CARE_MANAGE";
	public static final String CARE_INSPECT = "CARE_INSPECT";
	public static final String REWARD_MANAGE = "REWARD_MANAGE";
	public static final String PORTFOLIO_VALUE = "PORTFOLIO_VALUE";

	// Commissions (OWN = the agent's own)
	public static final String COMMISSION_VIEW = "COMMISSION_VIEW";
	public static final String COMMISSION_APPROVE = "COMMISSION_APPROVE";
	public static final String COMMISSION_PAY = "COMMISSION_PAY";

	// Agents (OWN = the caller's downline)
	public static final String AGENT_VIEW = "AGENT_VIEW";
	public static final String AGENT_CREATE = "AGENT_CREATE";
	public static final String AGENT_UPDATE = "AGENT_UPDATE";
	public static final String AGENT_APPROVE = "AGENT_APPROVE";

	// Bookings
	public static final String BOOKING_VIEW = "BOOKING_VIEW";
	public static final String BOOKING_CREATE = "BOOKING_CREATE";
	public static final String BOOKING_UPDATE = "BOOKING_UPDATE";
	public static final String BOOKING_CANCEL = "BOOKING_CANCEL";

	// Payments
	public static final String PAYMENT_VIEW = "PAYMENT_VIEW";
	public static final String PAYMENT_CREATE = "PAYMENT_CREATE";
	public static final String PAYMENT_UPDATE = "PAYMENT_UPDATE";
	public static final String PAYMENT_REFUND = "PAYMENT_REFUND";

	// Reports, audit, settings
	public static final String REPORT_VIEW = "REPORT_VIEW";
	public static final String REPORT_EXPORT = "REPORT_EXPORT";
	public static final String AUDIT_LOG_VIEW = "AUDIT_LOG_VIEW";
	public static final String SETTINGS_VIEW = "SETTINGS_VIEW";
	public static final String SETTINGS_UPDATE = "SETTINGS_UPDATE";

	// Own profile
	public static final String PROFILE_VIEW_OWN = "PROFILE_VIEW_OWN";
	public static final String PROFILE_UPDATE_OWN = "PROFILE_UPDATE_OWN";
}
