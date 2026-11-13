package com.miniGaj.com.party.entity;

import java.time.Instant;

import com.miniGaj.com.party.PartyEnums.ConsentType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * One consent decision (DPDP Act record keeping). Rows are never updated: the
 * latest row per type is the current state, older rows are the history.
 */
@Getter
@Setter
@Entity
@Table(name = "consents")
public class Consent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20, updatable = false)
	private ConsentType type;

	/** Version of the document that was accepted, e.g. "2026-10-21". */
	@Column(nullable = false, length = 20, updatable = false)
	private String version;

	@Column(nullable = false, updatable = false)
	private boolean granted;

	@Column(length = 45, updatable = false)
	private String ipAddress;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
