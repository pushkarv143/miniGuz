package com.miniGaj.com.iam.ratelimit;

import java.util.Locale;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Limits emails sent to one address regardless of who asks (or from how many IPs),
 * so password-reset / verification requests cannot be used to flood an inbox.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PerEmailLimit {

	private final RateLimiter rateLimiter;
	private final RateLimitRules rules;

	/** @return false when the address has had too many emails of this kind recently */
	public boolean allow(String ruleName, String email) {
		if (!rules.enabled()) {
			return true;
		}
		String key = ruleName + ":email:" + email.trim().toLowerCase(Locale.ROOT);
		boolean allowed = rateLimiter.tryAcquire(key, rules.get(ruleName)).allowed();
		if (!allowed) {
			log.warn("Rate limit {} reached for an email address; request ignored", ruleName);
		}
		return allowed;
	}
}
