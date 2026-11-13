package com.miniGaj.com.iam.ratelimit;

import java.time.Duration;

/**
 * Counts requests per key in a time window. The in-memory implementation is per
 * instance; for several instances behind a load balancer, provide a shared
 * (e.g. Redis-backed) implementation of this interface as a bean.
 */
public interface RateLimiter {

	record Limit(int permits, Duration window) {
	}

	/** @param retryAfter how long until the window resets, when not allowed */
	record Decision(boolean allowed, Duration retryAfter) {
	}

	Decision tryAcquire(String key, Limit limit);
}
