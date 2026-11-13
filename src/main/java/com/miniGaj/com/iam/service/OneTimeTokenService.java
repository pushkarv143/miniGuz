package com.miniGaj.com.iam.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.OneTimeToken;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.OneTimeTokenRepository;
import com.miniGaj.com.iam.security.SecureTokens;

import lombok.RequiredArgsConstructor;

/**
 * Issues and redeems single-use emailed tokens (verification, reset, invitation).
 * At most one token per user and kind is live: issuing a new one retires the old.
 */
@Service
@RequiredArgsConstructor
public class OneTimeTokenService {

	private final Clock clock;

	/** Returns the raw token for the email link; only its hash is stored. */
	@Transactional
	public <T extends OneTimeToken> String issue(OneTimeTokenRepository<T> repository, Supplier<T> factory,
			AppUser user, Duration ttl) {
		Instant now = clock.instant();
		retireAll(repository, user.getId());
		String raw = SecureTokens.newToken();
		T token = factory.get();
		token.setUser(user);
		token.setTokenHash(SecureTokens.hash(raw));
		token.setExpiresAt(now.plus(ttl));
		repository.save(token);
		return raw;
	}

	/**
	 * Marks the token used and returns it, retiring any other live token of the same kind.
	 *
	 * @param invalid error for unknown / already used tokens
	 * @param expired error for known but expired tokens
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public <T extends OneTimeToken> T redeem(OneTimeTokenRepository<T> repository, String rawToken,
			ErrorCode invalid, ErrorCode expired) {
		T token = peek(repository, rawToken, invalid, expired);
		retireAll(repository, token.getUser().getId());
		return token;
	}

	/** Checks a token without consuming it (e.g. to show the invitation page). */
	// Not readOnly: the lookup takes a row lock (SELECT ... FOR UPDATE).
	@Transactional(noRollbackFor = ApiException.class)
	public <T extends OneTimeToken> T peek(OneTimeTokenRepository<T> repository, String rawToken,
			ErrorCode invalid, ErrorCode expired) {
		if (rawToken == null || rawToken.isBlank()) {
			throw new ApiException(invalid);
		}
		T token = repository.findByTokenHash(SecureTokens.hash(rawToken))
				.filter(t -> t.getUsedAt() == null)
				.orElseThrow(() -> new ApiException(invalid));
		if (!token.getExpiresAt().isAfter(clock.instant())) {
			throw new ApiException(expired);
		}
		return token;
	}

	private <T extends OneTimeToken> void retireAll(OneTimeTokenRepository<T> repository, Long userId) {
		Instant now = clock.instant();
		repository.findByUser_IdAndUsedAtIsNull(userId).forEach(t -> t.setUsedAt(now));
	}
}
