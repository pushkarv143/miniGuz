package com.miniGaj.com.property;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.Set;

/** Value types of the property module. */
public final class PropertyEnums {

	private PropertyEnums() {
	}

	/**
	 * <pre>
	 * DRAFT -> KYC_SUBMITTED -> VERIFIED -> LISTED -> SOLD
	 *   ^           |
	 *   +-- REJECTED <-+          (any of DRAFT / REJECTED / VERIFIED) -> WITHDRAWN
	 * </pre>
	 */
	public enum PlotStatus {
		DRAFT, KYC_SUBMITTED, VERIFIED, REJECTED, LISTED, SOLD, WITHDRAWN;

		/** Land data (area, location, land records, documents) may only change before verification. */
		public boolean isEditable() {
			return this == DRAFT || this == REJECTED;
		}

		public boolean isClosed() {
			return this == SOLD || this == WITHDRAWN;
		}
	}

	public enum OnboardType {
		/** The owner registered the plot themselves. */
		ONLINE,
		/** An agent / employee registered it for the owner (the original "offline registration"). */
		ASSISTED
	}

	/** Area units in use in India, with their size in square metres. */
	public enum AreaUnit {
		SQ_METER("1"),
		SQ_FT("0.09290304"),
		/** Square yard. */
		GAJ("0.83612736"),
		ACRE("4046.8564224"),
		HECTARE("10000"),
		/** Pucca bigha (3025 sq yd). Bigha differs by state; plots should prefer GAJ / SQ_FT / ACRE. */
		BIGHA("2529.285264");

		private final BigDecimal squareMetres;

		AreaUnit(String squareMetres) {
			this.squareMetres = new BigDecimal(squareMetres);
		}

		public BigDecimal toSquareMetres(BigDecimal area) {
			return area.multiply(squareMetres).setScale(2, RoundingMode.HALF_UP);
		}
	}

	public enum PlotShape {
		RECTANGULAR, SQUARE, L_SHAPED, TRIANGULAR, IRREGULAR
	}

	public enum Facing {
		N, S, E, W, NE, NW, SE, SW
	}

	public enum DocumentType {
		SALE_DEED, REGISTRY, MUTATION_CERTIFICATE, TAX_RECEIPT, IDENTITY_PROOF, ADDRESS_PROOF, ENCUMBRANCE_CERTIFICATE,
		NOC, POWER_OF_ATTORNEY, OTHER;

		/** Needed before a plot can be submitted for verification (the original basic + full KYC). */
		public static final Set<DocumentType> REQUIRED_FOR_SUBMISSION = EnumSet.of(SALE_DEED, REGISTRY, IDENTITY_PROOF,
				ADDRESS_PROOF);
	}

	public enum IdDocumentKind {
		AADHAAR("^[2-9][0-9]{11}$"),
		PAN("^[A-Z]{5}[0-9]{4}[A-Z]$"),
		PASSPORT("^[A-Z][0-9]{7}$"),
		VOTER_ID("^[A-Z]{3}[0-9]{7}$"),
		DRIVING_LICENCE("^[A-Z]{2}[0-9]{2}[0-9A-Z]{11,13}$");

		private final String format;

		IdDocumentKind(String format) {
			this.format = format;
		}

		/** Upper-cased, spaces and dashes removed. */
		public static String normalize(String number) {
			return number == null ? null : number.replaceAll("[\\s-]", "").toUpperCase();
		}

		public boolean isValid(String normalized) {
			return normalized != null && normalized.matches(format);
		}
	}

	public enum DocumentStatus {
		PENDING, ACCEPTED, REJECTED
	}

	public enum MediaKind {
		IMAGE, VIDEO
	}

	public enum CheckResult {
		PASS, FAIL, NOT_APPLICABLE
	}
}
