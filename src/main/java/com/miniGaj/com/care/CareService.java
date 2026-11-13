package com.miniGaj.com.care;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.miniGaj.com.booking.api.BookingApi;
import com.miniGaj.com.care.CareDtos.ContractView;
import com.miniGaj.com.care.CareDtos.InspectionRequest;
import com.miniGaj.com.care.CareDtos.InspectionView;
import com.miniGaj.com.files.FileKind;
import com.miniGaj.com.files.FileService;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.CurrentUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.notification.NotificationService;
import com.miniGaj.com.property.PropertyEnums.PlotStatus;
import com.miniGaj.com.property.api.PropertyApi;
import com.miniGaj.com.property.api.PropertyApi.PlotSnapshot;

import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;

/**
 * Property care: owners far from their land pay for periodic inspections (boundary,
 * encroachment) by an assigned field agent, with photos and remarks.
 * <pre>
 *   customer requests (PENDING) -> staff activate + assign inspector (ACTIVE)
 *   -> inspections every N days -> EXPIRED after a year (or CANCELLED)
 * </pre>
 */
@Service
@RequiredArgsConstructor
public class CareService {

	private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
	private static final EnumSet<PlotStatus> CARE_STATUSES = EnumSet.of(PlotStatus.VERIFIED, PlotStatus.LISTED,
			PlotStatus.SOLD);

	private final CareContractRepository contractRepository;
	private final CareInspectionRepository inspectionRepository;
	private final PropertyApi propertyApi;
	private final BookingApi bookingApi;
	private final AppUserRepository userRepository;
	private final FileService fileService;
	private final AuthorizationService authorizationService;
	private final NotificationService notifications;
	private final Clock clock;

	/** Owners of a verified plot, or buyers of a unit in it, ask for care. */
	@Transactional
	public ContractView request(AuthenticatedUser caller, UUID plotId, CareContract.Plan plan) {
		PlotSnapshot plot = propertyApi.getByUuid(plotId);
		boolean owner = plot.ownerUserId().equals(caller.userId());
		boolean buyer = bookingApi.ownedBy(caller.userId()).stream().anyMatch(o -> o.plotId().equals(plot.id()));
		if (!owner && !buyer) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "Care can be requested for land you own");
		}
		if (!CARE_STATUSES.contains(plot.status())) {
			throw new ApiException(ErrorCode.CONFLICT, "Care is available for verified plots");
		}
		CareContract contract = new CareContract();
		contract.setPlotId(plot.id());
		contract.setCustomerUserId(caller.userId());
		contract.setPlan(plan);
		contract.setAnnualPrice(plan.annualPrice());
		contract.setInspectionIntervalDays(plan.intervalDays());
		contract.setTeamId(plot.teamId());
		contract.setBranchId(plot.branchId());
		try {
			contract = contractRepository.saveAndFlush(contract);
		} catch (DataIntegrityViolationException e) {
			throw new ApiException(ErrorCode.CONFLICT, "You already have care for this plot");
		}
		return view(contract, true);
	}

	@Transactional
	public ContractView activate(UUID contractId, Long inspectorUserId, LocalDate startDate) {
		CareContract contract = load(contractId);
		require(PermissionCodes.CARE_MANAGE, contract);
		if (contract.getStatus() != CareContract.Status.PENDING) {
			throw new ApiException(ErrorCode.CONFLICT, "Only PENDING contracts can be activated");
		}
		userRepository.findById(inspectorUserId).filter(u -> u.getUserType() == UserType.BACK_OFFICE)
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "The inspector must be an employee / agent"));
		contract.setStatus(CareContract.Status.ACTIVE);
		contract.setInspectorUserId(inspectorUserId);
		contract.setStartDate(startDate);
		contract.setEndDate(startDate.plusYears(1));
		contract.setNextInspectionDue(startDate.plusDays(contract.getInspectionIntervalDays()));
		notifications.notifyUser(contract.getCustomerUserId(), "Property care is active",
				"Your " + contract.getPlan() + " care plan runs from " + startDate + " to " + contract.getEndDate()
						+ ". First inspection by " + contract.getNextInspectionDue() + ".",
				null, "CARE", contract.getUuid());
		notifications.notifyUser(inspectorUserId, "New care assignment",
				"You inspect a plot every " + contract.getInspectionIntervalDays() + " days; first visit by "
						+ contract.getNextInspectionDue() + ".",
				null, "CARE", contract.getUuid());
		return view(contract, true);
	}

	@Transactional
	public ContractView cancel(UUID contractId, String reason) {
		CareContract contract = load(contractId);
		boolean customer = contract.getCustomerUserId().equals(callerId());
		if (customer) {
			if (contract.getStatus() != CareContract.Status.PENDING) {
				throw new ApiException(ErrorCode.CONFLICT, "An active plan is cancelled by our team; please contact support");
			}
		} else {
			require(PermissionCodes.CARE_MANAGE, contract);
		}
		if (contract.getStatus() != CareContract.Status.PENDING && contract.getStatus() != CareContract.Status.ACTIVE) {
			throw new ApiException(ErrorCode.CONFLICT, "The contract is already " + contract.getStatus());
		}
		contract.setStatus(CareContract.Status.CANCELLED);
		contract.setCancelReason(reason.trim());
		return view(contract, true);
	}

	/** The assigned inspector (or a manager) records a visit; the next one is scheduled. */
	@Transactional
	public ContractView inspect(UUID contractId, InspectionRequest request, MultipartFile photo) {
		CareContract contract = load(contractId);
		require(PermissionCodes.CARE_INSPECT, contract);
		if (contract.getStatus() != CareContract.Status.ACTIVE) {
			throw new ApiException(ErrorCode.CONFLICT, "Inspections are recorded on ACTIVE contracts");
		}
		if (request.inspectedOn().isBefore(contract.getStartDate())) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "The inspection date is before the contract start");
		}
		CareInspection inspection = new CareInspection();
		inspection.setContractId(contract.getId());
		inspection.setInspectorUserId(callerId());
		inspection.setInspectedOn(request.inspectedOn());
		inspection.setBoundaryIntact(request.boundaryIntact());
		inspection.setEncroachmentFound(request.encroachmentFound());
		inspection.setRemarks(request.remarks().trim());
		inspection.setLatitude(request.latitude());
		inspection.setLongitude(request.longitude());
		if (photo != null && !photo.isEmpty()) {
			inspection.setPhotoFileId(fileService.store(photo, "CARE_PHOTO", callerId(),
					EnumSet.of(FileKind.JPEG, FileKind.PNG, FileKind.WEBP, FileKind.HEIC), 10L * 1024 * 1024).getId());
		}
		inspection.setCreatedAt(clock.instant());
		inspectionRepository.save(inspection);
		contract.setNextInspectionDue(request.inspectedOn().plusDays(contract.getInspectionIntervalDays()));

		boolean problem = request.encroachmentFound() || !request.boundaryIntact();
		notifications.notifyUser(contract.getCustomerUserId(),
				problem ? "Attention needed on your plot" : "Your plot was inspected",
				"Inspection on " + request.inspectedOn() + ": boundary " + (request.boundaryIntact() ? "intact" : "DAMAGED")
						+ ", encroachment " + (request.encroachmentFound() ? "FOUND" : "none") + ".\n\n" + request.remarks().trim(),
				problem ? "MiniGaj: issue found at your plot. Check the app." : null, "CARE", contract.getUuid());
		return view(contract, true);
	}

	@Transactional(readOnly = true)
	public ContractView get(UUID contractId) {
		CareContract contract = load(contractId);
		require(PermissionCodes.CARE_VIEW, contract);
		return view(contract, true);
	}

	@Transactional(readOnly = true)
	public FileService.OpenedFile photo(UUID contractId, Long inspectionId) {
		CareContract contract = load(contractId);
		require(PermissionCodes.CARE_VIEW, contract);
		CareInspection inspection = inspectionRepository.findByIdAndContractId(inspectionId, contract.getId())
				.filter(i -> i.getPhotoFileId() != null)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Photo not found"));
		return fileService.open(inspection.getPhotoFileId());
	}

	/** Contracts within CARE_VIEW scope; {@code overdue} = inspections past due. */
	@Transactional(readOnly = true)
	public PageResponse<ContractView> list(CareContract.Status status, boolean overdue, Pageable pageable) {
		AccessScope scope = authorizationService.listScope(PermissionCodes.CARE_VIEW);
		LocalDate today = today();
		Specification<CareContract> spec = (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (status != null) {
				where.add(cb.equal(root.get("status"), status));
			}
			if (overdue) {
				where.add(cb.equal(root.get("status"), CareContract.Status.ACTIVE));
				where.add(cb.lessThan(root.get("nextInspectionDue"), today));
			}
			if (scope.scope() != PermissionScope.ALL) {
				List<Predicate> reach = new ArrayList<>();
				reach.add(cb.equal(root.get("customerUserId"), scope.userId()));
				reach.add(cb.equal(root.get("inspectorUserId"), scope.userId()));
				if (scope.scope() == PermissionScope.TEAM && scope.teamId() != null) {
					reach.add(cb.equal(root.get("teamId"), scope.teamId()));
				}
				if (scope.scope() == PermissionScope.BRANCH && scope.branchId() != null) {
					reach.add(cb.equal(root.get("branchId"), scope.branchId()));
				}
				where.add(cb.or(reach.toArray(Predicate[]::new)));
			}
			return cb.and(where.toArray(Predicate[]::new));
		};
		return PageResponse.of(contractRepository.findAll(spec, pageable), c -> view(c, false));
	}

	/** Daily: contracts past their end date expire. */
	@Scheduled(cron = "${care.expiry-cron:0 30 0 * * *}", zone = "Asia/Kolkata")
	@Transactional
	public int expireDue() {
		List<CareContract> ended = contractRepository.findByStatusAndEndDateBefore(CareContract.Status.ACTIVE, today());
		ended.forEach(c -> {
			c.setStatus(CareContract.Status.EXPIRED);
			notifications.notifyUser(c.getCustomerUserId(), "Your property care plan ended",
					"Your " + c.getPlan() + " care plan ended on " + c.getEndDate() + ". Renew it from the app to keep your land watched.",
					null, "CARE", c.getUuid());
		});
		return ended.size();
	}

	private ContractView view(CareContract c, boolean withInspections) {
		PlotSnapshot plot = propertyApi.get(c.getPlotId());
		List<InspectionView> inspections = withInspections
				? inspectionRepository.findByContractIdOrderByInspectedOnDescIdDesc(c.getId()).stream()
						.map(i -> new InspectionView(i.getId(), i.getInspectorUserId(), i.getInspectedOn(), i.isBoundaryIntact(),
								i.isEncroachmentFound(), i.getRemarks(), i.getPhotoFileId() != null, i.getLatitude(),
								i.getLongitude()))
						.toList()
				: null;
		boolean overdue = c.getStatus() == CareContract.Status.ACTIVE && c.getNextInspectionDue() != null
				&& c.getNextInspectionDue().isBefore(today());
		return new ContractView(c.getUuid(), plot.plotCode(), plot.title(), plot.village(), plot.district(), c.getPlan(),
				c.getStatus(), c.getAnnualPrice(), c.getInspectionIntervalDays(), c.getStartDate(), c.getEndDate(),
				c.getNextInspectionDue(), overdue, c.getCustomerUserId(), c.getInspectorUserId(), c.getCancelReason(),
				inspections);
	}

	private void require(String permission, CareContract contract) {
		authorizationService.requireScope(permission, contract::isReachedBy, "care " + contract.getUuid());
	}

	private CareContract load(UUID id) {
		return contractRepository.findByUuid(id).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Contract not found"));
	}

	private LocalDate today() {
		return LocalDate.now(clock.withZone(INDIA));
	}

	private static Long callerId() {
		return CurrentUser.get().orElseThrow().userId();
	}
}
