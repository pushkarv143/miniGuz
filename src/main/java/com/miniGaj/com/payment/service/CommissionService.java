package com.miniGaj.com.payment.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.booking.api.BookingApi;
import com.miniGaj.com.booking.api.BookingApi.BookingSnapshot;
import com.miniGaj.com.common.outbox.OutboxHandler;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.security.AccessScope;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.CurrentUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.notification.NotificationService;
import com.miniGaj.com.party.agent.AgentProfile;
import com.miniGaj.com.party.agent.AgentProfileRepository;
import com.miniGaj.com.payment.domain.Commission;
import com.miniGaj.com.payment.domain.CommissionRepository;
import com.miniGaj.com.payment.web.PaymentDtos.CommissionView;

import jakarta.persistence.criteria.Predicate;
import lombok.extern.slf4j.Slf4j;

/**
 * Settles a sale once it is registered, and agent commissions:
 * <ul>
 * <li>settlement: the buyer's money moves to the seller, minus the platform fee;</li>
 * <li>commission: the selling agent earns their rate (agent profile, else the default),
 * their sponsor an override share - accrued, approved, then paid by two different people.</li>
 * </ul>
 */
@Slf4j
@Service
public class CommissionService implements OutboxHandler {

	private final CommissionRepository commissionRepository;
	private final BookingApi bookingApi;
	private final AgentProfileRepository agentRepository;
	private final LedgerService ledger;
	private final AuthorizationService authorizationService;
	private final NotificationService notifications;
	private final Clock clock;
	private final BigDecimal platformFeePercent;
	private final BigDecimal defaultRate;
	private final BigDecimal sponsorOverrideRate;

	public CommissionService(CommissionRepository commissionRepository, BookingApi bookingApi,
			AgentProfileRepository agentRepository, LedgerService ledger, AuthorizationService authorizationService,
			NotificationService notifications, Clock clock,
			@Value("${payment.platform-fee-percent:1.0}") BigDecimal platformFeePercent,
			@Value("${payment.commission.default-rate:2.0}") BigDecimal defaultRate,
			@Value("${payment.commission.sponsor-override-rate:0.5}") BigDecimal sponsorOverrideRate) {
		this.commissionRepository = commissionRepository;
		this.bookingApi = bookingApi;
		this.agentRepository = agentRepository;
		this.ledger = ledger;
		this.authorizationService = authorizationService;
		this.notifications = notifications;
		this.clock = clock;
		this.platformFeePercent = platformFeePercent;
		this.defaultRate = defaultRate;
		this.sponsorOverrideRate = sponsorOverrideRate;
	}

	// --- Sale registered (outbox) -----------------------------------------------

	@Override
	public String eventType() {
		return BookingApi.EVENT_REGISTERED;
	}

	/** Idempotent: a booking is settled once (commissions exist afterwards). */
	@Override
	public void handle(Message message) {
		BookingSnapshot booking = bookingApi.get(message.number("bookingId"));
		if (commissionRepository.existsByBookingId(booking.id()) || settledWithoutAgent(booking.id())) {
			return;
		}
		BigDecimal price = booking.unitPrice();
		BigDecimal fee = percent(price, platformFeePercent);
		LedgerService.Refs refs = new LedgerService.Refs(booking.id(), null, null);
		ledger.journal("Sale " + booking.bookingNo() + " settled", refs)
				.debit(LedgerService.BUYER_ADVANCES, price)
				.credit(LedgerService.SELLER_PAYABLE, price.subtract(fee))
				.credit(LedgerService.PLATFORM_REVENUE, fee)
				.post();
		if (booking.agentUserId() == null) {
			return;
		}
		AgentProfile agent = agentRepository.findById(booking.agentUserId()).orElse(null);
		BigDecimal rate = agent != null && agent.getCommissionRate() != null ? agent.getCommissionRate() : defaultRate;
		accrue(booking, booking.agentUserId(), 0, rate);
		if (agent != null && agent.getSponsorUserId() != null && sponsorOverrideRate.signum() > 0) {
			accrue(booking, agent.getSponsorUserId(), 1, sponsorOverrideRate);
		}
	}

	private boolean settledWithoutAgent(Long bookingId) {
		return !ledger.isEmptyFor(bookingId, "Sale ");
	}

	private void accrue(BookingSnapshot booking, Long agentId, int level, BigDecimal rate) {
		Commission commission = new Commission();
		commission.setBookingId(booking.id());
		commission.setAgentUserId(agentId);
		commission.setLevel(level);
		commission.setBaseAmount(booking.unitPrice());
		commission.setRatePercent(rate);
		commission.setAmount(percent(booking.unitPrice(), rate));
		commission.setTeamId(booking.teamId());
		commission.setBranchId(booking.branchId());
		commission.setCreatedAt(clock.instant());
		commission = commissionRepository.save(commission);
		ledger.journal("Commission on " + booking.bookingNo() + (level == 0 ? "" : " (sponsor override)"),
				new LedgerService.Refs(booking.id(), null, commission.getId()))
				.debit(LedgerService.COMMISSION_EXPENSE, commission.getAmount())
				.credit(LedgerService.COMMISSION_PAYABLE, commission.getAmount())
				.post();
		notifications.notifyUser(agentId, "Commission earned on " + booking.bookingNo(),
				"You earned Rs " + commission.getAmount().toPlainString() + (level == 0 ? "" : " as sponsor")
						+ " on the sale " + booking.bookingNo() + ". It is paid out after approval.",
				null, "COMMISSION", commission.getId());
	}

	// --- Approval and payout ------------------------------------------------------

	@Transactional
	public CommissionView approve(Long commissionId) {
		Commission commission = load(commissionId);
		authorizationService.requireAccess(PermissionCodes.COMMISSION_APPROVE, commission.resourceRef());
		Long caller = callerId();
		if (caller.equals(commission.getAgentUserId())) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "You cannot approve your own commission");
		}
		if (commission.getStatus() != Commission.Status.ACCRUED) {
			throw new ApiException(ErrorCode.CONFLICT, "Only ACCRUED commissions can be approved");
		}
		commission.setStatus(Commission.Status.APPROVED);
		commission.setApprovedBy(caller);
		commission.setApprovedAt(clock.instant());
		return view(commission);
	}

	@Transactional
	public CommissionView pay(Long commissionId, String payoutReference) {
		Commission commission = load(commissionId);
		authorizationService.requireAccess(PermissionCodes.COMMISSION_PAY, commission.resourceRef());
		Long caller = callerId();
		if (commission.getStatus() != Commission.Status.APPROVED) {
			throw new ApiException(ErrorCode.CONFLICT, "Only APPROVED commissions can be paid");
		}
		if (caller.equals(commission.getApprovedBy()) || caller.equals(commission.getAgentUserId())) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "The payout is made by someone other than the approver and the agent");
		}
		commission.setStatus(Commission.Status.PAID);
		commission.setPaidBy(caller);
		commission.setPaidAt(clock.instant());
		commission.setPayoutReference(payoutReference.trim());
		ledger.journal("Commission payout " + payoutReference.trim(),
				new LedgerService.Refs(commission.getBookingId(), null, commission.getId()))
				.debit(LedgerService.COMMISSION_PAYABLE, commission.getAmount())
				.credit(LedgerService.BANK, commission.getAmount())
				.post();
		notifications.notifyUser(commission.getAgentUserId(), "Commission paid",
				"Rs " + commission.getAmount().toPlainString() + " was paid out (reference " + payoutReference.trim() + ").",
				null, "COMMISSION", commission.getId());
		return view(commission);
	}

	/** Commissions within COMMISSION_VIEW scope (agents: their own). */
	@Transactional(readOnly = true)
	public PageResponse<CommissionView> list(Commission.Status status, Pageable pageable) {
		AccessScope scope = authorizationService.listScope(PermissionCodes.COMMISSION_VIEW);
		Specification<Commission> spec = (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (status != null) {
				where.add(cb.equal(root.get("status"), status));
			}
			if (scope.scope() != PermissionScope.ALL) {
				List<Predicate> reach = new ArrayList<>();
				reach.add(cb.equal(root.get("agentUserId"), scope.userId()));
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
		return PageResponse.of(commissionRepository.findAll(spec, pageable), this::view);
	}

	private Commission load(Long id) {
		return commissionRepository.findByIdForUpdate(id)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Commission not found"));
	}

	private static Long callerId() {
		return CurrentUser.get().orElseThrow().userId();
	}

	private static BigDecimal percent(BigDecimal amount, BigDecimal rate) {
		return amount.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
	}

	CommissionView view(Commission c) {
		BookingSnapshot booking = bookingApi.get(c.getBookingId());
		return new CommissionView(c.getId(), c.getBookingId(), booking.uuid(), booking.bookingNo(), c.getAgentUserId(),
				c.getLevel(), c.getBaseAmount(),
				c.getRatePercent(), c.getAmount(), c.getStatus(), c.getApprovedBy(), c.getApprovedAt(), c.getPaidBy(),
				c.getPaidAt(), c.getPayoutReference(), c.getCreatedAt());
	}
}
