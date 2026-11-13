package com.miniGaj.com.common.idempotency;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.function.Supplier;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code Idempotency-Key} support for endpoints that must not run twice (payments,
 * refunds, payouts). Runs inside the caller's transaction: the key, the business
 * change and the stored response commit together, or not at all - a failed request
 * can simply be retried with the same key.
 */
@Service
@RequiredArgsConstructor
public class IdempotencyService {

	public static final String HEADER = "Idempotency-Key";
	private static final String IN_PROGRESS = "IN_PROGRESS";
	private static final String COMPLETED = "COMPLETED";

	private final IdempotencyKeyRepository repository;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	/**
	 * @param key         client key (null = not idempotent, just run)
	 * @param fingerprint what identifies the request (endpoint + body); a key reused
	 *                    with a different request is rejected
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public <T> T run(Long userId, String key, String fingerprint, Class<T> resultType, Supplier<T> action) {
		if (key == null || key.isBlank()) {
			return action.get();
		}
		if (key.length() > 100 || !key.matches("^[A-Za-z0-9._:-]+$")) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Idempotency-Key must be 1-100 letters, digits or ._:-");
		}
		String hash = sha256(fingerprint);
		IdempotencyKey existing = repository.findById(new IdempotencyKey.Id(userId, key)).orElse(null);
		if (existing != null) {
			if (!existing.getRequestHash().equals(hash)) {
				throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
			}
			if (!COMPLETED.equals(existing.getStatus())) {
				throw new ApiException(ErrorCode.REQUEST_IN_PROGRESS);
			}
			return jsonMapper.readValue(existing.getResponseBody(), resultType);
		}
		IdempotencyKey record = new IdempotencyKey();
		record.setUserId(userId);
		record.setIdempotencyKey(key);
		record.setRequestHash(hash);
		record.setStatus(IN_PROGRESS);
		record.setCreatedAt(clock.instant());
		try {
			// Flushing now makes a concurrent duplicate wait on the primary key, then fail.
			// Assigned (composite) id: save() merges and returns the managed copy - keep using that one.
			record = repository.saveAndFlush(record);
		} catch (DataIntegrityViolationException e) {
			throw new ApiException(ErrorCode.REQUEST_IN_PROGRESS);
		}
		T result = action.get();
		record.setStatus(COMPLETED);
		record.setResponseBody(jsonMapper.writeValueAsString(result));
		return result;
	}

	private static String sha256(String value) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(value.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
