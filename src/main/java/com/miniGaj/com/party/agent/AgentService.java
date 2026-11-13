package com.miniGaj.com.party.agent;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.common.db.Sequences;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.config.PhoneAuthProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.Role;
import com.miniGaj.com.iam.entity.Team;
import com.miniGaj.com.iam.entity.UserRole;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.RoleRepository;
import com.miniGaj.com.iam.repository.TeamRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.PhoneNumbers;
import com.miniGaj.com.iam.security.SystemRoles;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.iam.service.InvitationService;
import com.miniGaj.com.iam.service.SessionService;
import com.miniGaj.com.party.agent.AgentDtos.AgentView;
import com.miniGaj.com.party.agent.AgentDtos.CreateAgentRequest;
import com.miniGaj.com.party.agent.AgentDtos.SponsorRef;
import com.miniGaj.com.party.agent.AgentDtos.UpdateAgentRequest;
import com.miniGaj.com.party.dto.PartyDtos.AddressResponse;
import com.miniGaj.com.party.service.AddressService;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;

/**
 * The agent network (the original agent-registration / agent-list / inactive-agent
 * APIs). Rules:
 * <ul>
 * <li>An agent is a BACK_OFFICE user with the SALES_AGENT role and a profile placing
 * them under a sponsor; "downline" = everyone below in the sponsor tree.</li>
 * <li>Someone with AGENT_APPROVE reaching the new agent onboards them directly;
 * anyone else (e.g. an agent adding a sub-agent) puts them in the approval queue.</li>
 * <li>The password is never chosen or sent by the onboarder: on approval the agent
 * gets an invitation link and sets it themselves.</li>
 * <li>AGENT_* scopes: OWN = own downline, TEAM / BRANCH = that team / branch (plus
 * own downline), ALL = every agent.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class AgentService {

	static final int MAX_DEPTH = 10;

	private final AgentProfileRepository agentRepository;
	private final Sequences sequences;
	private final AppUserRepository userRepository;
	private final RoleRepository roleRepository;
	private final UserRoleRepository userRoleRepository;
	private final TeamRepository teamRepository;
	private final InvitationService invitationService;
	private final SessionService sessionService;
	private final AuthorizationService authorizationService;
	private final AuditService auditService;
	private final PhoneAuthProperties phoneProperties;
	private final AddressService addressService;
	private final Clock clock;

	// ------------------------------------------------------------------
	// Onboarding and approval
	// ------------------------------------------------------------------

	@Transactional
	public AgentView create(AuthenticatedUser caller, CreateAgentRequest request) {
		String email = request.email().trim().toLowerCase();
		if (userRepository.existsByEmailIgnoreCase(email)) {
			throw new ApiException(ErrorCode.DUPLICATE_EMAIL);
		}
		AgentProfile callerProfile = agentRepository.findById(caller.userId()).orElse(null);
		Long sponsorId = request.sponsorUserId() != null ? request.sponsorUserId()
				: callerProfile != null ? callerProfile.getUserId() : null;
		AgentProfile sponsor = null;
		if (sponsorId != null) {
			sponsor = agentRepository.findById(sponsorId)
					.orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND, "Sponsor is not an agent"));
			if (sponsor.getStatus() != AgentProfile.Status.ACTIVE) {
				throw new ApiException(ErrorCode.CONFLICT, "Only active agents can sponsor new agents");
			}
			if (sponsor.getDepth() + 1 > MAX_DEPTH) {
				throw new ApiException(ErrorCode.CONFLICT, "The agent network is limited to " + MAX_DEPTH + " levels");
			}
		}
		AppUser caller0 = loadUser(caller.userId());
		Team team = resolveTeam(request.teamId(), sponsor, caller0);
		Long teamId = team == null ? null : team.getId();
		Long branchId = team == null ? (caller0.getBranch() == null ? null : caller0.getBranch().getId())
				: team.getBranch().getId();

		// The new agent's position: below the sponsor, in the chosen team / branch.
		AgentProfile sponsorFinal = sponsor;
		authorizationService.requireScope(PermissionCodes.AGENT_CREATE,
				scope -> reachesPosition(scope, sponsorFinal, teamId, branchId, callerProfile), "new agent");

		AppUser user = new AppUser();
		user.setFirstName(request.firstName().trim());
		user.setLastName(blankToNull(request.lastName()));
		user.setEmail(email);
		user.setPhone(normalizePhone(request.phone(), "phone"));
		user.setUserType(UserType.BACK_OFFICE);
		user.setStatus(UserStatus.PENDING_INVITATION);
		user.setTeam(team);
		user.setBranch(team == null ? caller0.getBranch() : team.getBranch());
		user.setCreatedBy(caller.userId());
		try {
			user = userRepository.saveAndFlush(user);
		} catch (DataIntegrityViolationException e) {
			throw new ApiException(ErrorCode.DUPLICATE_EMAIL);
		}
		Role agentRole = roleRepository.findByName(SystemRoles.SALES_AGENT)
				.orElseThrow(() -> new IllegalStateException("SALES_AGENT role missing - did the migrations run?"));
		userRoleRepository.save(new UserRole(user, agentRole, caller.userId()));

		AgentProfile profile = new AgentProfile();
		profile.setUserId(user.getId());
		profile.setAgentCode(String.format("AG%06d", sequences.next("agent_code_seq")));
		profile.setSponsorUserId(sponsorId);
		profile.setPath((sponsor == null ? "/" : sponsor.getPath()) + user.getId() + "/");
		profile.setDepth(sponsor == null ? 0 : sponsor.getDepth() + 1);
		profile.setStatus(AgentProfile.Status.PENDING_APPROVAL);
		profile.setCommissionRate(request.commissionRate());
		profile.setDateOfBirth(request.dateOfBirth());
		profile.setGender(request.gender());
		profile.setMaritalStatus(request.maritalStatus());
		profile.setOccupation(blankToNull(request.occupation()));
		profile.setWhatsappNo(normalizePhone(request.whatsappNo(), "whatsappNo"));
		profile.setAlternateNo(normalizePhone(request.alternateNo(), "alternateNo"));
		profile.setPreferredLanguage(request.preferredLanguage() == null ? "en" : request.preferredLanguage());
		profile.setAgentType(request.agentType());
		profile.setCreatedBy(caller.userId());
		profile = agentRepository.saveAndFlush(profile);
		profile.setUser(user);
		if (request.address() != null) {
			addressService.add(user.getId(), request.address());
		}

		Map<String, Object> details = new LinkedHashMap<>();
		details.put("agentCode", profile.getAgentCode());
		details.put("email", email);
		details.put("sponsorUserId", String.valueOf(sponsorId));
		auditService.record(caller.userId(), AuditAction.AGENT_CREATED, "AGENT", user.getId(), null, details);

		// Managers / admins whose approval scope reaches the agent onboard directly.
		AgentProfile created = profile;
		boolean canApprove = authorizationService.scopeOf(caller.userId(), PermissionCodes.AGENT_APPROVE)
				.map(scope -> reachesPosition(scope, sponsorFinal, teamId, branchId, callerProfile)
						&& !Objects.equals(created.getUserId(), caller.userId()))
				.orElse(false);
		if (canApprove) {
			activate(profile, user, caller.userId());
		}
		return view(profile);
	}

	@Transactional
	public AgentView approve(AuthenticatedUser caller, Long agentUserId) {
		AgentProfile profile = load(agentUserId);
		requireReach(caller, PermissionCodes.AGENT_APPROVE, profile);
		ensureNotSelf(caller, profile);
		if (profile.getStatus() != AgentProfile.Status.PENDING_APPROVAL) {
			throw new ApiException(ErrorCode.CONFLICT, "Only agents waiting for approval can be approved");
		}
		activate(profile, profile.getUser(), caller.userId());
		return view(profile);
	}

	@Transactional
	public AgentView reject(AuthenticatedUser caller, Long agentUserId, String reason) {
		AgentProfile profile = load(agentUserId);
		requireReach(caller, PermissionCodes.AGENT_APPROVE, profile);
		ensureNotSelf(caller, profile);
		if (profile.getStatus() != AgentProfile.Status.PENDING_APPROVAL) {
			throw new ApiException(ErrorCode.CONFLICT, "Only agents waiting for approval can be rejected");
		}
		Instant now = clock.instant();
		profile.setStatus(AgentProfile.Status.REJECTED);
		profile.setRejectionReason(reason.trim());
		AppUser user = profile.getUser();
		user.setStatus(UserStatus.DELETED); // never invited, never able to sign in
		user.setDeletedAt(now);
		auditService.record(caller.userId(), AuditAction.AGENT_REJECTED, "AGENT", agentUserId, null,
				Map.of("reason", reason.trim()));
		return view(profile);
	}

	/** Commission rate and suspension. Suspending signs the agent out everywhere. */
	@Transactional
	public AgentView update(AuthenticatedUser caller, Long agentUserId, UpdateAgentRequest request) {
		AgentProfile profile = load(agentUserId);
		requireReach(caller, PermissionCodes.AGENT_UPDATE, profile);
		ensureNotSelf(caller, profile);
		Map<String, Object> before = new LinkedHashMap<>();
		Map<String, Object> after = new LinkedHashMap<>();
		if (request.commissionRate() != null && !Objects.equals(request.commissionRate(), profile.getCommissionRate())) {
			before.put("commissionRate", String.valueOf(profile.getCommissionRate()));
			profile.setCommissionRate(request.commissionRate());
			after.put("commissionRate", request.commissionRate());
		}
		if (request.status() != null && request.status() != profile.getStatus()) {
			changeStatus(profile, request.status());
			before.put("status", "previous");
			after.put("status", request.status());
		}
		if (!after.isEmpty()) {
			auditService.record(caller.userId(), AuditAction.AGENT_UPDATED, "AGENT", agentUserId, before, after);
		}
		return view(profile);
	}

	// ------------------------------------------------------------------
	// Reading
	// ------------------------------------------------------------------

	@Transactional(readOnly = true)
	public AgentView get(AuthenticatedUser caller, Long agentUserId) {
		AgentProfile profile = load(agentUserId);
		requireReach(caller, PermissionCodes.AGENT_VIEW, profile);
		return view(profile);
	}

	@Transactional(readOnly = true)
	public AgentView me(AuthenticatedUser caller) {
		return view(agentRepository.findById(caller.userId())
				.orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND, "You are not an agent")));
	}

	/**
	 * Agents the caller may see. {@code sponsorUserId} lists the direct sub-agents of
	 * one agent (the old "agent-list/{agentId}"), {@code status=PENDING_APPROVAL} is the
	 * approval queue (the old "inactive-agent-list").
	 */
	@Transactional(readOnly = true)
	public PageResponse<AgentView> list(AuthenticatedUser caller, AgentProfile.Status status, Long sponsorUserId,
			String search, Pageable pageable) {
		AccessScope scope = authorizationService.listScope(PermissionCodes.AGENT_VIEW);
		AgentProfile callerProfile = agentRepository.findById(caller.userId()).orElse(null);
		Specification<AgentProfile> spec = (root, query, cb) -> {
			Join<AgentProfile, AppUser> user = root.join("user");
			List<Predicate> where = new ArrayList<>();
			if (status != null) {
				where.add(cb.equal(root.get("status"), status));
			}
			if (sponsorUserId != null) {
				where.add(cb.equal(root.get("sponsorUserId"), sponsorUserId));
			}
			if (search != null && !search.isBlank()) {
				String like = "%" + search.trim().toLowerCase() + "%";
				where.add(cb.or(cb.like(cb.lower(user.get("firstName")), like),
						cb.like(cb.lower(cb.coalesce(user.get("lastName"), "")), like),
						cb.like(cb.lower(cb.coalesce(user.get("email"), "")), like),
						cb.like(cb.lower(root.get("agentCode")), like)));
			}
			if (scope.scope() != PermissionScope.ALL) {
				List<Predicate> reach = new ArrayList<>();
				if (callerProfile != null) {
					reach.add(cb.like(root.get("path"), callerProfile.getPath() + "%"));
				}
				if (scope.scope() == PermissionScope.TEAM && scope.teamId() != null) {
					reach.add(cb.equal(user.get("team").get("id"), scope.teamId()));
				}
				if (scope.scope() == PermissionScope.BRANCH && scope.branchId() != null) {
					reach.add(cb.equal(user.get("branch").get("id"), scope.branchId()));
				}
				where.add(reach.isEmpty() ? cb.disjunction() : cb.or(reach.toArray(Predicate[]::new)));
			}
			return cb.and(where.toArray(Predicate[]::new));
		};
		Page<AgentProfile> page = agentRepository.findAll(spec, pageable);
		return PageResponse.of(page, this::view);
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private void activate(AgentProfile profile, AppUser user, Long approverId) {
		profile.setStatus(AgentProfile.Status.ACTIVE);
		profile.setApprovedBy(approverId);
		profile.setApprovedAt(clock.instant());
		auditService.record(approverId, AuditAction.AGENT_APPROVED, "AGENT", profile.getUserId(), null,
				Map.of("agentCode", profile.getAgentCode()));
		invitationService.invite(user, approverId); // the agent sets their own password
	}

	private void changeStatus(AgentProfile profile, AgentProfile.Status target) {
		AppUser user = profile.getUser();
		if (target == AgentProfile.Status.SUSPENDED && profile.getStatus() == AgentProfile.Status.ACTIVE) {
			profile.setStatus(AgentProfile.Status.SUSPENDED);
			if (user.getStatus() == UserStatus.ACTIVE) {
				user.setStatus(UserStatus.INACTIVE);
			}
			user.setTokenVersion(user.getTokenVersion() + 1);
			sessionService.revokeAll(user.getId(), "AGENT_SUSPENDED", null);
		} else if (target == AgentProfile.Status.ACTIVE && profile.getStatus() == AgentProfile.Status.SUSPENDED) {
			profile.setStatus(AgentProfile.Status.ACTIVE);
			if (user.getStatus() == UserStatus.INACTIVE) {
				user.setStatus(UserStatus.ACTIVE);
			}
		} else {
			throw new ApiException(ErrorCode.CONFLICT, "Cannot change an agent from " + profile.getStatus() + " to " + target);
		}
	}

	/** Can a caller with {@code scope} act on an agent at this position? */
	private static boolean reachesPosition(AccessScope scope, AgentProfile sponsor, Long teamId, Long branchId,
			AgentProfile callerProfile) {
		return switch (scope.scope()) {
			case ALL -> true;
			case BRANCH -> (scope.branchId() != null && scope.branchId().equals(branchId)) || underCaller(sponsor, callerProfile);
			case TEAM -> (scope.teamId() != null && scope.teamId().equals(teamId)) || underCaller(sponsor, callerProfile);
			case OWN -> underCaller(sponsor, callerProfile);
		};
	}

	/** A new agent below {@code sponsor} is in the caller's downline when the sponsor is the caller or below. */
	private static boolean underCaller(AgentProfile sponsor, AgentProfile callerProfile) {
		return sponsor != null && sponsor.isInDownlineOf(callerProfile);
	}

	private void requireReach(AuthenticatedUser caller, String permission, AgentProfile target) {
		AgentProfile callerProfile = agentRepository.findById(caller.userId()).orElse(null);
		AppUser user = target.getUser();
		Long teamId = user.getTeam() == null ? null : user.getTeam().getId();
		Long branchId = user.getBranch() == null ? null : user.getBranch().getId();
		authorizationService.requireScope(permission, scope -> switch (scope.scope()) {
			case ALL -> true;
			case BRANCH -> (scope.branchId() != null && scope.branchId().equals(branchId)) || target.isInDownlineOf(callerProfile);
			case TEAM -> (scope.teamId() != null && scope.teamId().equals(teamId)) || target.isInDownlineOf(callerProfile);
			case OWN -> target.isInDownlineOf(callerProfile);
		}, "agent " + target.getUserId());
	}

	private static void ensureNotSelf(AuthenticatedUser caller, AgentProfile target) {
		if (target.getUserId().equals(caller.userId())) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "You cannot change your own agent account");
		}
	}

	private Team resolveTeam(Long teamId, AgentProfile sponsor, AppUser caller) {
		if (teamId != null) {
			return teamRepository.findById(teamId)
					.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Unknown team"));
		}
		if (sponsor != null) {
			AppUser sponsorUser = loadUser(sponsor.getUserId());
			if (sponsorUser.getTeam() != null) {
				return sponsorUser.getTeam();
			}
		}
		return caller.getTeam();
	}

	AgentView view(AgentProfile p) {
		AppUser u = p.getUser() != null ? p.getUser() : loadUser(p.getUserId());
		SponsorRef sponsor = null;
		if (p.getSponsorUserId() != null) {
			AppUser s = loadUser(p.getSponsorUserId());
			String code = agentRepository.findById(s.getId()).map(AgentProfile::getAgentCode).orElse(null);
			sponsor = new SponsorRef(s.getId(), s.getFullName(), code);
		}
		long downline = agentRepository.countByPathStartingWithAndUserIdNot(p.getPath(), p.getUserId());
		AddressResponse address = addressService.list(p.getUserId()).stream().findFirst().orElse(null);
		return new AgentView(u.getId(), p.getAgentCode(), u.getFirstName(), u.getLastName(), u.getEmail(), u.getPhone(),
				p.getStatus(), sponsor, p.getDepth(), downline, p.getCommissionRate(),
				u.getBranch() == null ? null : u.getBranch().getId(), u.getTeam() == null ? null : u.getTeam().getId(),
				p.getRejectionReason(), p.getApprovedAt(), p.getCreatedAt(), p.getDateOfBirth(), p.getGender(),
				p.getMaritalStatus(), p.getOccupation(), p.getWhatsappNo(), p.getAlternateNo(), p.getPreferredLanguage(),
				p.getAgentType(), address);
	}

	private AgentProfile load(Long agentUserId) {
		AgentProfile profile = agentRepository.findById(agentUserId)
				.orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND, "Agent not found"));
		if (profile.getUser() == null) {
			profile.setUser(loadUser(agentUserId));
		}
		return profile;
	}

	private AppUser loadUser(Long userId) {
		return userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
	}

	private String normalizePhone(String phone, String field) {
		if (phone == null || phone.isBlank()) {
			return null;
		}
		return PhoneNumbers.normalize(phone, phoneProperties.defaultCountryCode())
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Invalid phone number",
						List.of(Map.of("field", field, "message", "is not a valid phone number"))));
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
