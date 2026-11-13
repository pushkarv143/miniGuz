package com.miniGaj.com.party.service;

import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.iam.service.ClientInfo;
import com.miniGaj.com.party.PartyEnums.ConsentType;
import com.miniGaj.com.party.PartyProperties;
import com.miniGaj.com.party.dto.PartyDtos.ConsentStatus;
import com.miniGaj.com.party.entity.Consent;
import com.miniGaj.com.party.repository.ConsentRepository;

import lombok.RequiredArgsConstructor;

/**
 * Consent records (DPDP Act): every decision is a new row with the document
 * version and client address, so "what did this user agree to, and when" can
 * always be answered.
 */
@Service
@RequiredArgsConstructor
public class ConsentService {

	private final ConsentRepository consentRepository;
	private final AuditService auditService;
	private final PartyProperties properties;
	private final Clock clock;

	/** Records a decision on the current version of the document. */
	@Transactional
	public void record(Long userId, ConsentType type, boolean granted, String ipAddress) {
		Consent consent = new Consent();
		consent.setUserId(userId);
		consent.setType(type);
		consent.setVersion(currentVersion(type));
		consent.setGranted(granted);
		consent.setIpAddress(ipAddress);
		consent.setCreatedAt(clock.instant());
		consentRepository.save(consent);
		auditService.record(userId, AuditAction.CONSENT_RECORDED, "CONSENT", consent.getId(), null,
				Map.of("type", type, "granted", granted, "version", consent.getVersion()));
	}

	/**
	 * A user's own decision. Required consents (terms, privacy) can be (re-)accepted
	 * but not withdrawn here - withdrawing them means closing the account.
	 */
	@Transactional
	public List<ConsentStatus> decide(Long userId, ConsentType type, boolean granted) {
		if (type.isRequired() && !granted) {
			throw new ApiException(ErrorCode.CONFLICT,
					type + " is required to keep an account; close the account to withdraw it");
		}
		record(userId, type, granted, ClientInfo.current().ipAddress());
		return current(userId);
	}

	/**
	 * Customers onboarded at the office have not seen the terms yet; they accept the
	 * current Terms and Privacy Policy before booking or paying online themselves.
	 */
	@Transactional(readOnly = true)
	public void requireRequiredAccepted(Long userId) {
		boolean missing = current(userId).stream()
				.anyMatch(status -> status.type().isRequired() && !(status.granted() && status.upToDate()));
		if (missing) {
			throw new ApiException(ErrorCode.TERMS_NOT_ACCEPTED);
		}
	}

	@Transactional(readOnly = true)
	public List<ConsentStatus> current(Long userId) {
		return Arrays.stream(ConsentType.values()).map(type -> {
			String currentVersion = currentVersion(type);
			return consentRepository.findFirstByUserIdAndTypeOrderByCreatedAtDescIdDesc(userId, type)
					.map(c -> new ConsentStatus(type, c.isGranted(), c.getVersion(), currentVersion,
							// A withdrawn optional consent is a valid, current decision.
							!c.isGranted() || currentVersion.equals(c.getVersion()), c.getCreatedAt()))
					.orElse(new ConsentStatus(type, false, null, currentVersion, !type.isRequired(), null));
		}).toList();
	}

	private String currentVersion(ConsentType type) {
		PartyProperties.Consent versions = properties.consent();
		return switch (type) {
			case TERMS -> versions.termsVersion();
			case PRIVACY -> versions.privacyVersion();
			case MARKETING -> versions.marketingVersion();
		};
	}
}
