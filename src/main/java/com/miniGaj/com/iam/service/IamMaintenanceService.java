package com.miniGaj.com.iam.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.IamProperties;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Nightly purge of security data that has served its purpose. Audit logs are
 * never deleted. Uses JPQL so table names always resolve to the configured schema.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IamMaintenanceService {

	private static final List<String> ONE_TIME_TOKENS = List.of(
			"EmailVerificationToken", "PasswordResetToken", "InvitationToken", "OAuthLoginCode");

	@PersistenceContext
	private EntityManager entityManager;

	private final IamProperties properties;
	private final Clock clock;

	@Scheduled(cron = "${iam.maintenance.cron:0 30 3 * * *}")
	public void scheduledPurge() {
		Map<String, Integer> deleted = purge();
		log.info("IAM maintenance purged {}", deleted);
	}

	/** @return rows deleted per kind */
	@Transactional
	public Map<String, Integer> purge() {
		Instant now = clock.instant();
		IamProperties.Maintenance config = properties.maintenance();
		Instant tokenCutoff = now.minus(config.tokenRetention());
		Instant sessionCutoff = now.minus(config.sessionRetention());
		Map<String, Integer> deleted = new LinkedHashMap<>();

		for (String entity : ONE_TIME_TOKENS) {
			deleted.put(entity, entityManager.createQuery("delete from " + entity
					+ " t where (t.usedAt is not null or t.expiresAt < :now) and t.createdAt < :cutoff")
					.setParameter("now", now).setParameter("cutoff", tokenCutoff).executeUpdate());
		}
		deleted.put("OtpChallenge", entityManager.createQuery("delete from OtpChallenge c"
				+ " where (c.consumedAt is not null or c.expiresAt < :now) and c.createdAt < :cutoff")
				.setParameter("now", now).setParameter("cutoff", tokenCutoff).executeUpdate());
		deleted.put("TrustedDevice", entityManager.createQuery("delete from TrustedDevice d"
				+ " where d.revokedAt is not null and d.revokedAt < :cutoff")
				.setParameter("cutoff", sessionCutoff).executeUpdate());
		// Reuse detection only matters while the session can still be refreshed.
		deleted.put("RotatedRefreshToken", entityManager.createQuery("delete from RotatedRefreshToken r"
				+ " where r.session.id in (select s.id from UserSession s where s.revokedAt is not null or s.expiresAt < :now)")
				.setParameter("now", now).executeUpdate());
		deleted.put("UserSession", entityManager.createQuery("delete from UserSession s"
				+ " where (s.revokedAt is not null and s.revokedAt < :cutoff) or s.expiresAt < :cutoff")
				.setParameter("cutoff", sessionCutoff).executeUpdate());
		deleted.put("LoginAttempt", entityManager.createQuery("delete from LoginAttempt a where a.createdAt < :cutoff")
				.setParameter("cutoff", now.minus(config.loginAttemptRetention())).executeUpdate());
		return deleted;
	}
}
