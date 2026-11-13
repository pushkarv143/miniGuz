package com.miniGaj.com.party.referral;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.event.ReferralCodeValidator;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.party.agent.AgentProfile;
import com.miniGaj.com.party.agent.AgentProfileRepository;

import lombok.RequiredArgsConstructor;

/**
 * Codes typed at sign-up. One field serves two purposes, as in the original app:
 * an agent code (AG001001) attributes the new customer to that agent; a customer's
 * personal code records a referral, rewarded later (phase 18) once it qualifies.
 */
@Service
@RequiredArgsConstructor
public class ReferralService implements ReferralCodeValidator {

	/** No 0/O/1/I/L: codes are read out loud and typed on phones. */
	private static final char[] ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789".toCharArray();
	private static final int CODE_LENGTH = 8;
	private static final SecureRandom RANDOM = new SecureRandom();

	private final ReferralCodeRepository codeRepository;
	private final ReferralRepository referralRepository;
	private final AgentProfileRepository agentRepository;
	private final AppUserRepository userRepository;
	private final AuditService auditService;
	private final Clock clock;

	public record ReferralSummary(String code, Integer maxUses, int usedCount, List<ReferredFriend> referrals) {
	}

	public record ReferredFriend(String firstName, Referral.Status status, Instant joinedAt) {
	}

	/** What happened to a code at sign-up. */
	public record Applied(Long onboardedByAgentId, Long referrerUserId) {
		static final Applied NONE = new Applied(null, null);
	}

	@Override
	@Transactional(readOnly = true, propagation = Propagation.SUPPORTS)
	public void validate(String code) {
		boolean agent = agentRepository.findByAgentCode(code).filter(a -> a.getStatus() == AgentProfile.Status.ACTIVE).isPresent();
		boolean referral = codeRepository.findById(code).filter(ReferralCode::isUsable).isPresent();
		if (!agent && !referral) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Unknown or expired referral code",
					List.of(Map.of("field", "referralCode", "message", "is not a valid code")));
		}
	}

	/** Called from the sign-up event (same transaction); the code was validated before the account was created. */
	@Transactional
	public Applied apply(Long newUserId, String code) {
		if (code == null) {
			return Applied.NONE;
		}
		Optional<AgentProfile> agent = agentRepository.findByAgentCode(code)
				.filter(a -> a.getStatus() == AgentProfile.Status.ACTIVE);
		if (agent.isPresent()) {
			return new Applied(agent.get().getUserId(), null);
		}
		ReferralCode referralCode = codeRepository.findForUpdate(code).filter(ReferralCode::isUsable)
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Unknown or expired referral code"));
		if (referralCode.getOwnerUserId().equals(newUserId)) {
			return Applied.NONE;
		}
		referralCode.setUsedCount(referralCode.getUsedCount() + 1);
		Referral referral = new Referral();
		referral.setReferrerUserId(referralCode.getOwnerUserId());
		referral.setReferredUserId(newUserId);
		referral.setCode(code);
		referral.setStatus(Referral.Status.PENDING);
		referral.setCreatedAt(clock.instant());
		referralRepository.save(referral);
		auditService.record(newUserId, AuditAction.REFERRAL_RECORDED, "REFERRAL", referral.getId(), null,
				Map.of("referrerUserId", referralCode.getOwnerUserId(), "code", code));
		return new Applied(null, referralCode.getOwnerUserId());
	}

	/** The caller's own code (created on first use) and the friends who joined with it. */
	@Transactional
	public ReferralSummary mine(Long userId) {
		AppUser user = userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
		if (user.getUserType() != UserType.CUSTOMER) {
			throw new ApiException(ErrorCode.ACCESS_DENIED, "Referral codes are for customers; agents share their agent code");
		}
		ReferralCode code = codeRepository.findByOwnerUserId(userId).orElseGet(() -> create(userId));
		List<ReferredFriend> friends = referralRepository.findByReferrerUserIdOrderByCreatedAtDesc(userId).stream()
				.map(r -> new ReferredFriend(userRepository.findById(r.getReferredUserId()).map(AppUser::getFirstName)
						.orElse("-"), r.getStatus(), r.getCreatedAt()))
				.toList();
		return new ReferralSummary(code.getCode(), code.getMaxUses(), code.getUsedCount(), friends);
	}

	/**
	 * Marks the referral of {@code referredUserId} as qualified (first successful
	 * payment). Idempotent.
	 *
	 * @return the referral when it changed state now
	 */
	@Transactional
	public Optional<Referral> qualify(Long referredUserId) {
		return referralRepository.findByReferredUserId(referredUserId)
				.filter(r -> r.getStatus() == Referral.Status.PENDING)
				.map(r -> {
					r.setStatus(Referral.Status.QUALIFIED);
					r.setQualifiedAt(clock.instant());
					return r;
				});
	}

	/** QUALIFIED -> REWARDED once the referrer got their reward. */
	@Transactional
	public void markRewarded(Long referralId) {
		referralRepository.findById(referralId).filter(r -> r.getStatus() == Referral.Status.QUALIFIED).ifPresent(r -> {
			r.setStatus(Referral.Status.REWARDED);
			r.setRewardedAt(clock.instant());
		});
	}

	private ReferralCode create(Long userId) {
		for (int attempt = 0; attempt < 5; attempt++) {
			ReferralCode code = new ReferralCode();
			code.setCode(randomCode());
			code.setOwnerUserId(userId);
			code.setCreatedAt(clock.instant());
			if (codeRepository.existsById(code.getCode())) {
				continue;
			}
			try {
				return codeRepository.saveAndFlush(code);
			} catch (DataIntegrityViolationException e) {
				// Lost a race on the same code; try another.
			}
		}
		throw new IllegalStateException("Could not allocate a unique referral code");
	}

	private static String randomCode() {
		char[] code = new char[CODE_LENGTH];
		for (int i = 0; i < CODE_LENGTH; i++) {
			code[i] = ALPHABET[RANDOM.nextInt(ALPHABET.length)];
		}
		return new String(code);
	}
}
