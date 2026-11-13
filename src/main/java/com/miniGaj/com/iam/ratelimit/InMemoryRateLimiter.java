package com.miniGaj.com.iam.ratelimit;

import java.time.Clock;
import java.time.Duration;

import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

/**
 * Fixed-window counters held in memory (bounded, idle keys expire). Good for a
 * single instance; when scaling out, add a shared (e.g. Redis) {@link RateLimiter}
 * bean marked {@code @Primary}.
 */
@Component
public class InMemoryRateLimiter implements RateLimiter {

	private static final class Window {
		long startMillis;
		int count;
	}

	private final Clock clock;
	private final Cache<String, Window> windows = Caffeine.newBuilder()
			.maximumSize(200_000)
			.expireAfterAccess(Duration.ofHours(2))
			.build();

	public InMemoryRateLimiter(Clock clock) {
		this.clock = clock;
	}

	@Override
	public Decision tryAcquire(String key, Limit limit) {
		long now = clock.millis();
		long windowMillis = limit.window().toMillis();
		Window window = windows.get(key, k -> new Window());
		synchronized (window) {
			if (window.count == 0 || now - window.startMillis >= windowMillis) {
				window.startMillis = now;
				window.count = 0;
			}
			if (window.count >= limit.permits()) {
				return new Decision(false, Duration.ofMillis(window.startMillis + windowMillis - now));
			}
			window.count++;
			return new Decision(true, Duration.ZERO);
		}
	}

	/** For tests. */
	public void reset() {
		windows.invalidateAll();
	}
}
