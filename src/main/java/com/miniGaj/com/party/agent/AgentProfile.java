package com.miniGaj.com.party.agent;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.miniGaj.com.common.Enum.Gender;
import com.miniGaj.com.common.Enum.MaritalStatus;
import com.miniGaj.com.iam.entity.AppUser;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * An agent in the sales network (the original ChannelUser / agent UserDetails).
 * Login, roles and team/branch stay on the IAM user; this holds the network data and
 * the agent's personal details. The address lives in the shared addresses table.
 */
@Getter
@Setter
@Entity
@Table(name = "agent_profiles")
public class AgentProfile {

	public enum Status {
		/** Onboarded by someone without approval rights; waits in the approval queue. */
		PENDING_APPROVAL,
		ACTIVE,
		SUSPENDED,
		REJECTED
	}

	/** The old userRoleType: what the agent brings to the platform. */
	public enum AgentType {
		/** Brings in land: finds owners and lists their plots. */
		PLOT_LISTING,
		/** Brings in buyers: sells listed plots. */
		PLOT_SELLING,
		BOTH
	}

	@Id
	@Column(name = "user_id")
	private Long userId;

	/** Read-only view of the IAM user, for queries (name, email, team, branch). */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id", insertable = false, updatable = false)
	private AppUser user;

	@Column(nullable = false, length = 20)
	private String agentCode;

	private Long sponsorUserId;

	/** '/root id/.../own id/' - every agent below has this as a prefix. */
	@Column(nullable = false, length = 1000)
	private String path;

	@Column(nullable = false)
	private int depth;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Status status;

	/** % of the sale earned by this agent; null = the default plan. */
	@Column(precision = 5, scale = 2)
	private BigDecimal commissionRate;

	private Long createdBy;

	private Long approvedBy;

	private Instant approvedAt;

	@Column(length = 500)
	private String rejectionReason;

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
	@Column(length = 20)
	private AgentType agentType;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(nullable = false)
	private Instant updatedAt;

	/** True for this agent and every agent below it. */
	public boolean isInDownlineOf(AgentProfile ancestor) {
		return ancestor != null && path.startsWith(ancestor.getPath());
	}
}
