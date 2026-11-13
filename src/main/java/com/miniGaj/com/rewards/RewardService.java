package com.miniGaj.com.rewards;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.common.outbox.OutboxHandler;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.security.CurrentUser;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.notification.NotificationService;
import com.miniGaj.com.party.referral.Referral;
import com.miniGaj.com.party.referral.ReferralService;
import com.miniGaj.com.rewards.RewardDtos.CampaignRequest;
import com.miniGaj.com.rewards.RewardDtos.MyRewards;

import lombok.extern.slf4j.Slf4j;

/**
 * Credits for customers. A referral pays off when the referred friend's first payment
 * succeeds (consumed from the payment module's PAYMENT_SUCCEEDED outbox event); bonus
 * campaigns grant fixed credits. Each source rewards a user once.
 */
@Slf4j
@Service
public class RewardService implements OutboxHandler {

	static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

	private final RewardRepository rewardRepository;
	private final BonusCampaignRepository campaignRepository;
	private final ReferralService referralService;
	private final AppUserRepository userRepository;
	private final NotificationService notifications;
	private final AuditService auditService;
	private final Clock clock;
	private final BigDecimal referralAmount;
	private final int referralValidDays;

	public RewardService(RewardRepository rewardRepository, BonusCampaignRepository campaignRepository,
			ReferralService referralService, AppUserRepository userRepository, NotificationService notifications,
			AuditService auditService, Clock clock,
			@Value("${rewards.referral-amount:1000}") BigDecimal referralAmount,
			@Value("${rewards.referral-valid-days:365}") int referralValidDays) {
		this.rewardRepository = rewardRepository;
		this.campaignRepository = campaignRepository;
		this.referralService = referralService;
		this.userRepository = userRepository;
		this.notifications = notifications;
		this.auditService = auditService;
		this.clock = clock;
		this.referralAmount = referralAmount;
		this.referralValidDays = referralValidDays;
	}

	// --- Referral rewards (outbox: PAYMENT_SUCCEEDED) -----------------------------

	@Override
	public String eventType() {
		return "PAYMENT_SUCCEEDED";
	}

	@Override
	public void handle(Message message) {
		Long payer = message.number("payerUserId");
		referralService.qualify(payer).ifPresent(referral -> reward(referral));
	}

	private void reward(Referral referral) {
		String source = "referral:" + referral.getId();
		if (!rewardRepository.existsByUserIdAndTypeAndSourceRef(referral.getReferrerUserId(), Reward.Type.REFERRAL, source)) {
			Reward reward = new Reward();
			reward.setUserId(referral.getReferrerUserId());
			reward.setType(Reward.Type.REFERRAL);
			reward.setAmount(referralAmount);
			reward.setSourceRef(source);
			reward.setExpiresOn(today().plusDays(referralValidDays));
			reward.setCreatedAt(clock.instant());
			rewardRepository.save(reward);
			String friend = userRepository.findById(referral.getReferredUserId()).map(u -> u.getFirstName()).orElse("Your friend");
			notifications.notifyUser(referral.getReferrerUserId(), "You earned Rs " + referralAmount.toPlainString(),
					friend + " made their first payment on MiniGaj. Rs " + referralAmount.toPlainString()
							+ " credit is now in your account (valid " + referralValidDays + " days).",
					"MiniGaj: Rs " + referralAmount.toPlainString() + " referral reward credited.", "REWARD", reward.getId());
		}
		referralService.markRewarded(referral.getId());
	}

	// --- Campaigns ------------------------------------------------------------------

	@Transactional
	public BonusCampaign createCampaign(CampaignRequest request) {
		if (request.endsOn().isBefore(request.startsOn())) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "endsOn must not be before startsOn");
		}
		BonusCampaign campaign = new BonusCampaign();
		campaign.setName(request.name().trim());
		campaign.setCategory(request.category().trim().toUpperCase());
		campaign.setAmount(request.amount());
		campaign.setStartsOn(request.startsOn());
		campaign.setEndsOn(request.endsOn());
		campaign.setValidDays(request.validDays() == null ? 365 : request.validDays());
		campaign.setCreatedBy(CurrentUser.get().orElseThrow().userId());
		campaign.setCreatedAt(clock.instant());
		return campaignRepository.save(campaign);
	}

	@Transactional(readOnly = true)
	public List<BonusCampaign> campaigns() {
		return campaignRepository.findAllByOrderByStartsOnDesc();
	}

	@Transactional
	public Reward grant(Long campaignId, Long userId) {
		BonusCampaign campaign = campaignRepository.findById(campaignId)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Campaign not found"));
		if (!campaign.isRunningOn(today())) {
			throw new ApiException(ErrorCode.CONFLICT, "The campaign is not running today");
		}
		userRepository.findById(userId).filter(u -> u.getUserType() == UserType.CUSTOMER)
				.orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND, "No customer with id " + userId));
		String source = "campaign:" + campaignId;
		if (rewardRepository.existsByUserIdAndTypeAndSourceRef(userId, Reward.Type.BONUS, source)) {
			throw new ApiException(ErrorCode.CONFLICT, "This customer already received this bonus");
		}
		Reward reward = new Reward();
		reward.setUserId(userId);
		reward.setType(Reward.Type.BONUS);
		reward.setAmount(campaign.getAmount());
		reward.setSourceRef(source);
		reward.setCampaignId(campaignId);
		reward.setExpiresOn(today().plusDays(campaign.getValidDays()));
		reward.setCreatedAt(clock.instant());
		reward = rewardRepository.save(reward);
		auditService.record(CurrentUser.get().orElseThrow().userId(), AuditAction.SETTINGS_UPDATED, "REWARD", reward.getId(),
				null, Map.of("granted", campaign.getName(), "userId", userId));
		notifications.notifyUser(userId, campaign.getName() + ": Rs " + campaign.getAmount().toPlainString() + " credit",
				"Rs " + campaign.getAmount().toPlainString() + " credit was added to your account. Use it before "
						+ reward.getExpiresOn() + ".",
				null, "REWARD", reward.getId());
		return reward;
	}

	/** Staff mark a credit as used (e.g. discounted from a payment), with a reference. */
	@Transactional
	public Reward redeem(Long rewardId, String reference) {
		Reward reward = rewardRepository.findById(rewardId)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Reward not found"));
		if (reward.getStatus() != Reward.Status.AVAILABLE || reward.getExpiresOn().isBefore(today())) {
			throw new ApiException(ErrorCode.CONFLICT, "Only available, unexpired credits can be redeemed");
		}
		reward.setStatus(Reward.Status.REDEEMED);
		reward.setRedeemedAt(clock.instant());
		reward.setRedeemedRef(reference.trim());
		return reward;
	}

	@Transactional(readOnly = true)
	public MyRewards mine(Long userId) {
		List<Reward> rewards = rewardRepository.findByUserIdOrderByCreatedAtDesc(userId);
		BigDecimal available = rewards.stream()
				.filter(r -> r.getStatus() == Reward.Status.AVAILABLE && !r.getExpiresOn().isBefore(today()))
				.map(Reward::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
		return new MyRewards(available, rewards.stream().map(RewardDtos::view).toList());
	}

	@Scheduled(cron = "${rewards.expiry-cron:0 15 0 * * *}", zone = "Asia/Kolkata")
	@Transactional
	public int expireDue() {
		List<Reward> expired = rewardRepository.findByStatusAndExpiresOnBefore(Reward.Status.AVAILABLE, today());
		expired.forEach(r -> r.setStatus(Reward.Status.EXPIRED));
		return expired.size();
	}

	private LocalDate today() {
		return LocalDate.now(clock.withZone(INDIA));
	}
}
