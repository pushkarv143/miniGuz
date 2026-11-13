package com.miniGaj.com.iam.entity;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.miniGaj.com.iam.enums.RecordStatus;
import com.miniGaj.com.iam.enums.UserType;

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

@Getter
@Setter
@Entity
@Table(name = "roles")
public class Role {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 64)
	private String name;

	private String description;

	/** Only users of this type may hold the role (stops customers receiving back-office roles). */
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private UserType userType;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private RecordStatus status = RecordStatus.ACTIVE;

	/** Seeded role: cannot be deleted or renamed. */
	@Column(nullable = false)
	private boolean systemRole;

	/** Assigning it, or managing its holders, requires USER_PRIVILEGED_MANAGE. */
	@Column(nullable = false)
	private boolean privileged;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(nullable = false)
	private Instant updatedAt;
}
