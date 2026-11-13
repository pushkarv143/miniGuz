package com.miniGaj.com.iam.service;

import java.time.Clock;

import org.springframework.data.domain.Limit;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.PasswordHistory;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.PasswordHistoryRepository;
import com.miniGaj.com.iam.security.PasswordPolicy;

import lombok.RequiredArgsConstructor;

/** Every password write goes through here: policy, reuse check, hashing, history. */
@Service
@RequiredArgsConstructor
public class PasswordService {

	private final PasswordEncoder passwordEncoder;
	private final PasswordPolicy passwordPolicy;
	private final PasswordHistoryRepository passwordHistoryRepository;
	private final IamProperties properties;
	private final Clock clock;

	/** Hash used to spend the same time on unknown accounts as on real ones (no user enumeration by timing). */
	private volatile String dummyHash;

	public boolean matches(String rawPassword, String passwordHash) {
		if (passwordHash == null) {
			burnTime(rawPassword);
			return false;
		}
		return passwordEncoder.matches(rawPassword, passwordHash);
	}

	public void burnTime(String rawPassword) {
		if (dummyHash == null) {
			dummyHash = passwordEncoder.encode("timing-equalisation-only");
		}
		passwordEncoder.matches(rawPassword == null ? "" : rawPassword, dummyHash);
	}

	/** Re-hash on login when the stored hash uses an outdated algorithm/parameters. */
	public void upgradeIfNeeded(AppUser user, String rawPassword) {
		if (passwordEncoder.upgradeEncoding(user.getPasswordHash())) {
			user.setPasswordHash(passwordEncoder.encode(rawPassword));
		}
	}

	/** Initial password of a brand-new (already persisted) user. */
	@Transactional
	public void setInitialPassword(AppUser user, String rawPassword) {
		passwordPolicy.validate(rawPassword, user.getEmail());
		apply(user, rawPassword);
	}

	/** Password change / reset of an existing user: policy + no reuse of recent passwords. */
	@Transactional
	public void changePassword(AppUser user, String rawPassword) {
		passwordPolicy.validate(rawPassword, user.getEmail());
		ensureNotRecentlyUsed(user, rawPassword);
		apply(user, rawPassword);
	}

	private void ensureNotRecentlyUsed(AppUser user, String rawPassword) {
		if (user.getPasswordHash() != null && passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
			throw new ApiException(ErrorCode.PASSWORD_REUSED);
		}
		int historyCount = properties.password().historyCount();
		if (historyCount <= 0) {
			return;
		}
		boolean reused = passwordHistoryRepository
				.findByUser_IdOrderByCreatedAtDesc(user.getId(), Limit.of(historyCount)).stream()
				.anyMatch(previous -> passwordEncoder.matches(rawPassword, previous.getPasswordHash()));
		if (reused) {
			throw new ApiException(ErrorCode.PASSWORD_REUSED);
		}
	}

	private void apply(AppUser user, String rawPassword) {
		String hash = passwordEncoder.encode(rawPassword);
		user.setPasswordHash(hash);
		user.setPasswordChangedAt(clock.instant());
		user.setForcePasswordChange(false);
		passwordHistoryRepository.save(new PasswordHistory(user, hash));
	}
}
