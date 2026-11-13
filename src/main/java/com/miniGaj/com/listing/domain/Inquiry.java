package com.miniGaj.com.listing.domain;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.miniGaj.com.iam.security.ResourceRef;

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

/** A customer question about a listing; a lead for the assigned agent. */
@Getter
@Setter
@Entity
@Table(name = "inquiries")
public class Inquiry {

	public enum Status {
		NEW, CONTACTED, CLOSED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long listingId;

	@Column(nullable = false)
	private Long customerUserId;

	@Column(nullable = false, length = 2000)
	private String message;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private Status status = Status.NEW;

	private Long assignedToUserId;

	private Long teamId;

	private Long branchId;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(nullable = false)
	private Instant updatedAt;

	/** Lead scope: OWN = assigned to me, TEAM / BRANCH = of my team / branch. */
	public ResourceRef leadRef() {
		return new ResourceRef(assignedToUserId, teamId, branchId);
	}
}
