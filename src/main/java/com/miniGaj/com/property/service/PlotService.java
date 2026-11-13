package com.miniGaj.com.property.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.common.db.Sequences;
import com.miniGaj.com.common.geo.IndiaLocations;
import com.miniGaj.com.common.outbox.OutboxService;
import com.miniGaj.com.files.FileService;
import com.miniGaj.com.files.StoredFile;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.Branch;
import com.miniGaj.com.iam.entity.Team;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.RecordStatus;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.BranchRepository;
import com.miniGaj.com.iam.repository.TeamRepository;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.notification.NotificationService;
import com.miniGaj.com.property.api.PropertyApi;
import com.miniGaj.com.property.PropertyEnums.DocumentStatus;
import com.miniGaj.com.property.PropertyEnums.DocumentType;
import com.miniGaj.com.property.PropertyEnums.OnboardType;
import com.miniGaj.com.property.PropertyEnums.PlotStatus;
import com.miniGaj.com.property.VerificationCheck;
import com.miniGaj.com.property.domain.Plot;
import com.miniGaj.com.property.domain.PlotCheck;
import com.miniGaj.com.property.domain.PlotCheckRepository;
import com.miniGaj.com.property.domain.PlotDocument;
import com.miniGaj.com.property.domain.PlotDocumentRepository;
import com.miniGaj.com.property.domain.PlotMediaRepository;
import com.miniGaj.com.property.domain.PlotRepository;
import com.miniGaj.com.property.domain.PlotStatusChange;
import com.miniGaj.com.property.domain.PlotStatusChangeRepository;
import com.miniGaj.com.property.web.PlotDtos.CheckView;
import com.miniGaj.com.property.web.PlotDtos.DocumentView;
import com.miniGaj.com.property.web.PlotDtos.MediaView;
import com.miniGaj.com.property.web.PlotDtos.PlotDetail;
import com.miniGaj.com.property.web.PlotDtos.PlotRequest;
import com.miniGaj.com.property.web.PlotDtos.PlotSummary;
import com.miniGaj.com.property.web.PlotDtos.StatusView;

import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;

/** Plot registration, editing and the owner side of the status flow. */
@Service
@RequiredArgsConstructor
public class PlotService {

	private static final DateTimeFormatter YEAR = DateTimeFormatter.ofPattern("yy").withZone(ZoneOffset.UTC);

	private final PlotRepository plotRepository;
	private final PlotDocumentRepository documentRepository;
	private final PlotMediaRepository mediaRepository;
	private final PlotCheckRepository checkRepository;
	private final PlotStatusChangeRepository historyRepository;
	private final AppUserRepository userRepository;
	private final PlotAccess access;
	private final FileService fileService;
	private final Sequences sequences;
	private final AuditService auditService;
	private final NotificationService notifications;
	private final BranchRepository branchRepository;
	private final TeamRepository teamRepository;
	private final AuthorizationService authorizationService;
	private final OutboxService outbox;
	private final IndiaLocations locations;
	private final Clock clock;
	/** Branch code that plots customers register online are routed to (blank = none, head office routes them). */
	@Value("${property.online-plots.default-branch-code:}")
	private String defaultOnlineBranchCode;

	// ------------------------------------------------------------------
	// Registration and editing
	// ------------------------------------------------------------------

	/**
	 * @param ownerUserId null = the caller registers their own plot (customers);
	 *                    otherwise an employee / agent registers it for that customer
	 */
	@Transactional
	public PlotDetail create(AuthenticatedUser caller, Long ownerUserId, PlotRequest request) {
		Plot plot = new Plot();
		if (ownerUserId == null) {
			if (caller.userType() != UserType.CUSTOMER) {
				throw new ApiException(ErrorCode.VALIDATION_FAILED,
						"Employees register plots for a customer: POST /api/v1/plots/on-behalf/{ownerUserId}");
			}
			plot.setOwnerUserId(caller.userId());
			plot.setOnboardType(OnboardType.ONLINE);
			// Nobody from a branch brought it in: route it to the configured default branch, if any.
			plot.setBranchId(defaultOnlineBranchId());
		} else {
			if (caller.userType() != UserType.BACK_OFFICE) {
				throw new ApiException(ErrorCode.ACCESS_DENIED, "Only employees and agents register plots for others");
			}
			AppUser owner = userRepository.findById(ownerUserId)
					.filter(u -> u.getUserType() == UserType.CUSTOMER && u.getStatus() != UserStatus.DELETED)
					.orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND, "No customer with id " + ownerUserId));
			AppUser registrar = userRepository.findById(caller.userId()).orElseThrow();
			plot.setOwnerUserId(owner.getId());
			plot.setRegisteredByUserId(registrar.getId());
			plot.setTeamId(registrar.getTeam() == null ? null : registrar.getTeam().getId());
			plot.setBranchId(registrar.getBranch() == null ? null : registrar.getBranch().getId());
			plot.setOnboardType(OnboardType.ASSISTED);
		}
		applyLandData(plot, request);
		applyCommercialData(plot, request);
		plot.setStatus(PlotStatus.DRAFT);
		// The new plot as it will be stored must be within the caller's PROPERTY_CREATE reach.
		access.require(PermissionCodes.PROPERTY_CREATE, plot);

		plot.setPlotCode("PLT-" + YEAR.format(clock.instant()) + "-" + String.format("%06d", sequences.next("plot_code_seq")));
		plot = plotRepository.saveAndFlush(plot);
		recordStatus(plot, null, PlotStatus.DRAFT, caller.userId(), null);
		auditService.record(caller.userId(), AuditAction.PLOT_CREATED, "PLOT", plot.getPlotCode(), null,
				Map.of("ownerUserId", plot.getOwnerUserId(), "onboardType", plot.getOnboardType()));
		return detail(plot);
	}

	/** Land data only while DRAFT / REJECTED; afterwards only title, description and prices. */
	@Transactional
	public PlotDetail update(UUID plotId, PlotRequest request) {
		Plot plot = access.loadForUpdate(plotId);
		access.require(PermissionCodes.PROPERTY_UPDATE, plot);
		if (plot.getStatus().isClosed() || plot.getStatus() == PlotStatus.KYC_SUBMITTED) {
			throw new ApiException(ErrorCode.CONFLICT, "A " + plot.getStatus() + " plot cannot be edited");
		}
		if (plot.getStatus().isEditable()) {
			applyLandData(plot, request);
		} else if (landDataChanged(plot, request)) {
			throw new ApiException(ErrorCode.CONFLICT,
					"Land details of a verified plot cannot change; withdraw it and register again if they are wrong");
		}
		applyCommercialData(plot, request);
		auditService.record(PlotAccess.callerId(), AuditAction.PLOT_UPDATED, "PLOT", plot.getPlotCode(), null, null);
		return detail(plot);
	}

	@Transactional(readOnly = true)
	public PlotDetail get(UUID plotId) {
		Plot plot = access.load(plotId);
		access.requireRead(plot);
		return detail(plot);
	}

	/** Plots within the caller's PROPERTY_UPDATE reach (their own, or their team's / branch's / all). */
	@Transactional(readOnly = true)
	public PageResponse<PlotSummary> list(PlotStatus status, String search, boolean unroutedOnly, Pageable pageable) {
		return PageResponse.of(plotRepository.findAll(access.scopeFilter(PermissionCodes.PROPERTY_UPDATE)
				.and(filters(status, search, unroutedOnly)), pageable), PlotService::summary);
	}

	/**
	 * Routes a plot to a branch (and optionally a team): its reviewers, listings and leads
	 * follow. Head office only: PROPERTY_APPROVE with ALL scope, or SETTINGS_UPDATE.
	 */
	@Transactional
	public PlotDetail route(UUID plotId, Long branchId, Long teamId) {
		Plot plot = access.loadForUpdate(plotId);
		if (!authorizationService.currentUserHas(PermissionCodes.SETTINGS_UPDATE)) {
			authorizationService.requireScope(PermissionCodes.PROPERTY_APPROVE, s -> s.scope() == PermissionScope.ALL,
					"routing of plot " + plot.getPlotCode());
		}
		if (plot.getStatus().isClosed()) {
			throw new ApiException(ErrorCode.CONFLICT, "A " + plot.getStatus() + " plot cannot be re-routed");
		}
		Branch branch = branchRepository.findById(branchId).filter(b -> b.getStatus() == RecordStatus.ACTIVE)
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "No active branch with id " + branchId));
		if (teamId != null) {
			Team team = teamRepository.findById(teamId).filter(t -> t.getStatus() == RecordStatus.ACTIVE)
					.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "No active team with id " + teamId));
			if (!team.getBranch().getId().equals(branch.getId())) {
				throw new ApiException(ErrorCode.VALIDATION_FAILED, "Team " + team.getName() + " is not in branch "
						+ branch.getName());
			}
		}
		Map<String, Object> before = new HashMap<>();
		before.put("branchId", plot.getBranchId());
		before.put("teamId", plot.getTeamId());
		plot.setBranchId(branch.getId());
		plot.setTeamId(teamId);
		Map<String, Object> after = new HashMap<>();
		after.put("branchId", plot.getBranchId());
		after.put("teamId", plot.getTeamId());
		auditService.record(PlotAccess.callerId(), AuditAction.PLOT_UPDATED, "PLOT", plot.getPlotCode(), before, after);
		// Listings and their unassigned leads move along (listing module, after commit).
		outbox.publish(PropertyApi.EVENT_PLOT_ROUTED, "PLOT", plot.getId(), Map.of("plotId", plot.getId()));
		return detail(plot);
	}

	/** Plots waiting for verification within the caller's PROPERTY_APPROVE reach. */
	@Transactional(readOnly = true)
	public PageResponse<PlotSummary> reviewQueue(Pageable pageable) {
		return PageResponse.of(plotRepository.findAll(access.scopeFilter(PermissionCodes.PROPERTY_APPROVE)
				.and(filters(PlotStatus.KYC_SUBMITTED, null)), pageable), PlotService::summary);
	}

	// ------------------------------------------------------------------
	// Owner side of the status flow
	// ------------------------------------------------------------------

	/** DRAFT / REJECTED -> KYC_SUBMITTED, once the required documents are there. */
	@Transactional
	public PlotDetail submit(UUID plotId) {
		Plot plot = access.loadForUpdate(plotId);
		access.require(PermissionCodes.PROPERTY_UPDATE, plot);
		if (!plot.getStatus().isEditable()) {
			throw new ApiException(ErrorCode.CONFLICT, "Only DRAFT or REJECTED plots can be submitted");
		}
		List<DocumentType> missing = missingDocuments(plot);
		if (!missing.isEmpty()) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Upload the required documents first",
					Map.of("missingDocuments", missing));
		}
		if (blank(plot.getKhasraNumber()) && blank(plot.getSurveyNumber()) && blank(plot.getPlotNumber())) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED,
					"Give at least one land record number (khasra, survey or plot number)");
		}
		PlotStatus from = plot.getStatus();
		plot.setStatus(PlotStatus.KYC_SUBMITTED);
		plot.setKycSubmittedAt(clock.instant());
		plot.setRejectionReason(null);
		recordStatus(plot, from, PlotStatus.KYC_SUBMITTED, PlotAccess.callerId(), null);
		notifications.notifyUser(plot.getOwnerUserId(), "Plot " + plot.getPlotCode() + " submitted for verification",
				"We received the documents of plot " + plot.getPlotCode() + ". Our team will verify them and let you know.",
				null, "PLOT", plot.getPlotCode());
		return detail(plot);
	}

	@Transactional
	public PlotDetail withdraw(UUID plotId, String reason) {
		Plot plot = access.loadForUpdate(plotId);
		access.require(PermissionCodes.PROPERTY_UPDATE, plot);
		Set<PlotStatus> allowed = EnumSet.of(PlotStatus.DRAFT, PlotStatus.REJECTED, PlotStatus.VERIFIED,
				PlotStatus.KYC_SUBMITTED);
		if (!allowed.contains(plot.getStatus())) {
			throw new ApiException(ErrorCode.CONFLICT, "A " + plot.getStatus() + " plot cannot be withdrawn"
					+ (plot.getStatus() == PlotStatus.LISTED ? "; close its listing first" : ""));
		}
		PlotStatus from = plot.getStatus();
		plot.setStatus(PlotStatus.WITHDRAWN);
		recordStatus(plot, from, PlotStatus.WITHDRAWN, PlotAccess.callerId(), reason);
		return detail(plot);
	}

	// ------------------------------------------------------------------
	// Shared helpers (also used by the review service)
	// ------------------------------------------------------------------

	void recordStatus(Plot plot, PlotStatus from, PlotStatus to, Long by, String reason) {
		PlotStatusChange change = new PlotStatusChange();
		change.setPlotId(plot.getId());
		change.setFromStatus(from);
		change.setToStatus(to);
		change.setChangedBy(by);
		change.setReason(reason);
		change.setCreatedAt(clock.instant());
		historyRepository.save(change);
		if (from != null) {
			auditService.record(by, AuditAction.PLOT_STATUS_CHANGED, "PLOT", plot.getPlotCode(),
					Map.of("status", from), reason == null ? Map.of("status", to) : Map.of("status", to, "reason", reason));
		}
	}

	List<DocumentType> missingDocuments(Plot plot) {
		Set<DocumentType> present = EnumSet.noneOf(DocumentType.class);
		documentRepository.findByPlotIdOrderByIdAsc(plot.getId()).stream()
				.filter(d -> d.getStatus() != DocumentStatus.REJECTED)
				.forEach(d -> present.add(d.getType()));
		return DocumentType.REQUIRED_FOR_SUBMISSION.stream().filter(t -> !present.contains(t)).sorted().toList();
	}

	PlotDetail detail(Plot plot) {
		List<DocumentView> documents = documentRepository.findByPlotIdOrderByIdAsc(plot.getId()).stream()
				.map(this::documentView).toList();
		List<MediaView> media = mediaRepository.findByPlotIdOrderByCoverDescSortOrderAscIdAsc(plot.getId()).stream()
				.map(m -> new MediaView(m.getId(), m.getKind(), fileService.get(m.getFileId()).getContentType(),
						m.getCategory(), m.getCaption(), m.isCover(), m.getSortOrder(), m.getLatitude(), m.getLongitude(),
						m.getCreatedAt()))
				.toList();
		Map<VerificationCheck, PlotCheck> recorded = new java.util.EnumMap<>(VerificationCheck.class);
		checkRepository.findByPlotId(plot.getId()).forEach(c -> recorded.put(c.getCheck(), c));
		List<CheckView> checks = new ArrayList<>();
		for (VerificationCheck check : VerificationCheck.values()) {
			PlotCheck c = recorded.get(check);
			if (c != null || check.mandatory()) {
				checks.add(new CheckView(check, check.label(), check.mandatory(), c == null ? null : c.getResult(),
						c == null ? null : c.getNote(), c == null ? null : c.getCheckedBy(), c == null ? null : c.getCheckedAt()));
			}
		}
		List<StatusView> history = historyRepository.findByPlotIdOrderByCreatedAtAscIdAsc(plot.getId()).stream()
				.map(h -> new StatusView(h.getFromStatus(), h.getToStatus(), h.getChangedBy(), h.getReason(), h.getCreatedAt()))
				.toList();
		return new PlotDetail(summary(plot), plot.getDescription(), plot.getShape(), plot.getFacing(), plot.isCornerPlot(),
				plot.getRoadWidthFt(), plot.getAddressLine(), plot.getTehsil(), plot.getCountry(), plot.getPostalCode(),
				plot.getLandmark(), plot.getLatitude(), plot.getLongitude(), plot.getKhasraNumber(), plot.getKhataNumber(),
				plot.getSurveyNumber(), plot.getPlotNumber(), plot.getRegistryNumber(), plot.getMarketValue(),
				plot.getGovernmentRate(), plot.getTeamId(), plot.getBranchId(), plot.getKycSubmittedAt(),
				plot.getVerifiedAt(), plot.getRejectionReason(),
				plot.getStatus().isEditable() ? missingDocuments(plot) : List.of(), documents, media, checks, history);
	}

	DocumentView documentView(PlotDocument d) {
		StoredFile file = fileService.get(d.getFileId());
		String masked = d.getIdNumberLast4() == null ? null : "XXXX XXXX " + d.getIdNumberLast4();
		return new DocumentView(d.getId(), d.getType(), file.getOriginalName(), file.getContentType(), file.getSizeBytes(),
				d.getIdDocumentKind(), masked, d.getStatus(), d.getReviewNote(), d.getReviewedAt(), d.getCreatedAt());
	}

	static PlotSummary summary(Plot p) {
		return new PlotSummary(p.getUuid(), p.getPlotCode(), p.getStatus(), p.getTitle(), p.getPlotType(), p.getArea(),
				p.getAreaUnit(), p.getAreaSqM(), p.getVillage(), p.getDistrict(), p.getState(), p.getAskingPrice(),
				p.getOwnerUserId(), p.getRegisteredByUserId(), p.getOnboardType(), p.getCreatedAt(), p.getKycSubmittedAt(),
				p.getTeamId(), p.getBranchId());
	}

	private static Specification<Plot> filters(PlotStatus status, String search) {
		return filters(status, search, false);
	}

	private static Specification<Plot> filters(PlotStatus status, String search, boolean unroutedOnly) {
		return (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (status != null) {
				where.add(cb.equal(root.get("status"), status));
			}
			if (unroutedOnly) {
				where.add(cb.isNull(root.get("branchId")));
				where.add(cb.isNull(root.get("teamId")));
			}
			if (search != null && !search.isBlank()) {
				String like = "%" + search.trim().toLowerCase() + "%";
				where.add(cb.or(cb.like(cb.lower(root.get("plotCode")), like),
						cb.like(cb.lower(cb.coalesce(root.get("title"), "")), like),
						cb.like(cb.lower(cb.coalesce(root.get("village"), "")), like),
						cb.like(cb.lower(cb.coalesce(root.get("district"), "")), like),
						cb.like(cb.lower(cb.coalesce(root.get("khasraNumber"), "")), like)));
			}
			return cb.and(where.toArray(Predicate[]::new));
		};
	}

	private void applyLandData(Plot plot, PlotRequest r) {
		String country = r.country() == null ? IndiaLocations.INDIA : r.country();
		IndiaLocations.Location location = locations.check(country, r.state(), r.district(), r.postalCode());
		plot.setPlotType(r.plotType());
		plot.setArea(r.area());
		plot.setAreaUnit(r.areaUnit());
		plot.setAreaSqM(r.areaUnit().toSquareMetres(r.area()));
		plot.setShape(r.shape());
		plot.setFacing(r.facing());
		plot.setCornerPlot(Boolean.TRUE.equals(r.cornerPlot()));
		plot.setRoadWidthFt(r.roadWidthFt());
		plot.setAddressLine(trim(r.addressLine()));
		plot.setVillage(trim(r.village()));
		plot.setTehsil(trim(r.tehsil()));
		plot.setDistrict(location.district());
		plot.setState(location.state());
		plot.setCountry(country);
		plot.setPostalCode(location.postalCode());
		plot.setLandmark(trim(r.landmark()));
		if ((r.latitude() == null) != (r.longitude() == null)) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Give both latitude and longitude, or neither");
		}
		plot.setLatitude(r.latitude());
		plot.setLongitude(r.longitude());
		plot.setKhasraNumber(trim(r.khasraNumber()));
		plot.setKhataNumber(trim(r.khataNumber()));
		plot.setSurveyNumber(trim(r.surveyNumber()));
		plot.setPlotNumber(trim(r.plotNumber()));
		plot.setRegistryNumber(trim(r.registryNumber()));
	}

	private static void applyCommercialData(Plot plot, PlotRequest r) {
		plot.setTitle(trim(r.title()));
		plot.setDescription(trim(r.description()));
		plot.setAskingPrice(r.askingPrice());
		plot.setMarketValue(r.marketValue());
		plot.setGovernmentRate(r.governmentRate());
	}

	private static boolean landDataChanged(Plot p, PlotRequest r) {
		return p.getPlotType() != r.plotType() || p.getArea().compareTo(r.area()) != 0 || p.getAreaUnit() != r.areaUnit()
				|| !java.util.Objects.equals(p.getKhasraNumber(), trim(r.khasraNumber()))
				|| !java.util.Objects.equals(p.getSurveyNumber(), trim(r.surveyNumber()))
				|| !java.util.Objects.equals(p.getState(), r.state().trim())
				|| !java.util.Objects.equals(p.getDistrict(), trim(r.district()));
	}

	/** {@code property.online-plots.default-branch-code}; null when unset or not an active branch. */
	private Long defaultOnlineBranchId() {
		if (blank(defaultOnlineBranchCode)) {
			return null;
		}
		return branchRepository.findByCodeIgnoreCase(defaultOnlineBranchCode.trim())
				.filter(b -> b.getStatus() == RecordStatus.ACTIVE).map(Branch::getId).orElse(null);
	}

	private static String trim(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}

	private static boolean blank(String value) {
		return value == null || value.isBlank();
	}

	Instant now() {
		return clock.instant();
	}
}
