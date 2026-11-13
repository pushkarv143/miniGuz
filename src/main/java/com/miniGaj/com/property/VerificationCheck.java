package com.miniGaj.com.property;

import java.util.Arrays;
import java.util.List;

/**
 * The land-verification checklist, from the original LandVerificationHelper. A plot
 * is VERIFIED only when every mandatory check passed (NOT_APPLICABLE allowed where
 * {@link #canBeNotApplicable}). Optional checks are recorded when relevant (e.g.
 * RERA for colony plots).
 */
public enum VerificationCheck {

	// Title and ownership
	ORIGINAL_SALE_DEED_SEEN("Original sale deed seen", true, false),
	TITLE_CLEAR("Title is clear", true, false),
	MOTHER_DEED_VERIFIED("Mother deed verified", false, true),
	OWNERSHIP_CHAIN_VERIFIED("Ownership chain (30 years) verified", true, false),
	OWNER_NAME_IN_GOVT_RECORDS("Seller's name in government land records", true, false),
	JAMABANDI_VERIFIED("Jamabandi / record of rights verified", false, true),
	KHASRA_VERIFIED("Khasra / survey number verified", true, false),
	MUTATION_COMPLETED("Mutation completed in seller's name", true, false),
	POWER_OF_ATTORNEY_VALID("Power of attorney valid (if any)", false, true),
	// Encumbrances and disputes
	ENCUMBRANCE_CERTIFICATE_CHECKED("Encumbrance certificate checked", true, false),
	NO_LOAN_ON_PROPERTY("No loan / mortgage on the property", true, false),
	NO_LEGAL_DISPUTES("No legal disputes", true, false),
	COURT_CASES_CHECKED("Court cases searched", false, true),
	NO_PENDING_DUES("No pending dues", false, true),
	PROPERTY_TAX_CLEARED("Property tax cleared", true, true),
	// Approvals and land use
	LAND_TYPE_CONFIRMED("Land use type confirmed", true, false),
	CLU_APPROVED("Change of land use approved", false, true),
	AUTHORITY_APPROVED("Development authority approval", false, true),
	LAYOUT_APPROVED("Layout plan approved", false, true),
	COLONY_LEGAL("Colony is legal / regularised", false, true),
	RERA_REGISTERED("RERA registered", false, true),
	ALLOTMENT_LETTER_AVAILABLE("Allotment letter available", false, true),
	POSSESSION_LETTER_AVAILABLE("Possession letter available", false, true),
	NOCS_COLLECTED("Required NOCs collected", false, true),
	// Site
	SITE_VISITED("Site visited", true, false),
	BOUNDARY_VERIFIED("Boundaries match the documents", true, false),
	ROAD_ACCESS_AVAILABLE("Road access available", true, false),
	NO_ENCROACHMENT("No encroachment", true, false),
	BASIC_INFRASTRUCTURE_AVAILABLE("Water / electricity / drainage available", false, true),
	LOCAL_INQUIRY_DONE("Local inquiry done", false, true),
	// Professional review
	LAWYER_VERIFIED("Verified by a lawyer", false, true),
	BANK_LOAN_ELIGIBLE("Eligible for bank loan", false, true);

	private final String label;
	private final boolean mandatory;
	private final boolean canBeNotApplicable;

	VerificationCheck(String label, boolean mandatory, boolean canBeNotApplicable) {
		this.label = label;
		this.mandatory = mandatory;
		this.canBeNotApplicable = canBeNotApplicable;
	}

	public String label() {
		return label;
	}

	public boolean mandatory() {
		return mandatory;
	}

	public boolean canBeNotApplicable() {
		return canBeNotApplicable;
	}

	public static List<VerificationCheck> mandatoryChecks() {
		return Arrays.stream(values()).filter(VerificationCheck::mandatory).toList();
	}
}
