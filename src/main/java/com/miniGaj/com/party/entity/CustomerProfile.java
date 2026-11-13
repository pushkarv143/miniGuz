package com.miniGaj.com.party.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import com.miniGaj.com.common.Enum.Gender;
import com.miniGaj.com.common.Enum.MaritalStatus;
import com.miniGaj.com.iam.enums.SignupChannel;
import com.miniGaj.com.party.PartyEnums.CustomerIntent;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * Personal details and preferences of a customer (the original UserDetails +
 * UserProfile). Keyed by the IAM user id; login data stays in {@code users}.
 */
@Getter
@Setter
@Entity
@Table(name = "customer_profiles")
public class CustomerProfile {

	@Id
	private Long userId;

	private LocalDate dateOfBirth;

	@Enumerated(EnumType.STRING)
	@Column(length = 10)
	private Gender gender;

	@Enumerated(EnumType.STRING)
	@Column(length = 10)
	private MaritalStatus maritalStatus;

	@Column(length = 100)
	private String occupation;

	@Column(length = 20)
	private String whatsappNo;

	@Column(length = 20)
	private String alternateNo;

	@Column(nullable = false, length = 10)
	private String preferredLanguage = "en";

	@Enumerated(EnumType.STRING)
	@Column(length = 10)
	private CustomerIntent intent;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private SignupChannel signupChannel = SignupChannel.WEB;

	/** Employee / agent who created the account; null for self sign-up. */
	private Long onboardedByUserId;

	@Column(precision = 19, scale = 2)
	private BigDecimal budgetMin;

	@Column(precision = 19, scale = 2)
	private BigDecimal budgetMax;

	/** Plot types of interest (RESIDENTIAL, COMMERCIAL, ...). */
	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(nullable = false, columnDefinition = "varchar(30)[]")
	private List<String> investmentCategories = new ArrayList<>();

	/** Cities / countries of interest, e.g. JAIPUR, DUBAI. */
	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(nullable = false, columnDefinition = "varchar(50)[]")
	private List<String> preferredMarkets = new ArrayList<>();

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(nullable = false)
	private Instant updatedAt;

	public static CustomerProfile emptyFor(Long userId) {
		CustomerProfile profile = new CustomerProfile();
		profile.setUserId(userId);
		return profile;
	}
}
