package com.miniGaj.com.party;

/** Value types of the party module. */
public final class PartyEnums {

	private PartyEnums() {
	}

	/** Why the customer is here (the original userRoleType buyer / seller / both). */
	public enum CustomerIntent {
		BUYER, SELLER, BOTH
	}

	public enum AddressType {
		HOME, OFFICE, KYC, OTHER
	}

	public enum ConsentType {
		/** Terms of use - required to have an account. */
		TERMS,
		/** Privacy policy / DPDP notice - required to have an account. */
		PRIVACY,
		/** Offers and updates - optional, can be withdrawn any time. */
		MARKETING;

		public boolean isRequired() {
			return this != MARKETING;
		}
	}
}
