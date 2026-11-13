package com.miniGaj.com.iam.entity;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;

import com.miniGaj.com.iam.enums.PermissionEffect;
import com.miniGaj.com.iam.enums.PermissionScope;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** A per-user override on top of role permissions. DENY > ALLOW > role > default deny. */
@Getter
@Setter
@Entity
@Table(name = "user_permissions")
public class UserPermission {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private AppUser user;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "permission_id", nullable = false)
	private Permission permission;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 5)
	private PermissionEffect effect;

	/** Scope for ALLOW overrides; null means ALL. Ignored for DENY. */
	@Enumerated(EnumType.STRING)
	@Column(length = 10)
	private PermissionScope scope;

	private Long createdBy;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
