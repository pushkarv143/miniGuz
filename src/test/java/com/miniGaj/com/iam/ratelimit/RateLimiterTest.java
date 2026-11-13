package com.miniGaj.com.iam.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.ratelimit.RateLimiter.Limit;
import com.miniGaj.com.iam.support.TestProperties;

class RateLimiterTest {

	/** A clock the test moves by hand. */
	static final class MutableClock extends Clock {
		Instant now = Instant.parse("2026-10-21T10:00:00Z");

		@Override
		public Instant instant() {
			return now;
		}

		@Override
		public java.time.ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}
	}

	@Test
	void allowsUpToTheLimitPerKeyThenResetsWithTheWindow() {
		MutableClock clock = new MutableClock();
		InMemoryRateLimiter limiter = new InMemoryRateLimiter(clock);
		Limit limit = new Limit(2, Duration.ofMinutes(1));

		assertThat(limiter.tryAcquire("a", limit).allowed()).isTrue();
		assertThat(limiter.tryAcquire("a", limit).allowed()).isTrue();
		RateLimiter.Decision blocked = limiter.tryAcquire("a", limit);
		assertThat(blocked.allowed()).isFalse();
		assertThat(blocked.retryAfter()).isEqualTo(Duration.ofMinutes(1));
		assertThat(limiter.tryAcquire("b", limit).allowed()).as("other keys unaffected").isTrue();

		clock.now = clock.now.plusSeconds(45);
		assertThat(limiter.tryAcquire("a", limit).retryAfter()).isEqualTo(Duration.ofSeconds(15));
		clock.now = clock.now.plusSeconds(15);
		assertThat(limiter.tryAcquire("a", limit).allowed()).isTrue();
	}

	@Test
	void rulesUseDefaultsAndAcceptOverrides() {
		RateLimitRules rules = new RateLimitRules(withRules(Map.of("login", "3/30s")));
		assertThat(rules.get("login")).isEqualTo(new Limit(3, Duration.ofSeconds(30)));
		assertThat(rules.get("register")).isEqualTo(new Limit(5, Duration.ofMinutes(10)));
		assertThat(rules.ruleForPath("/api/v1/auth/backoffice/login")).contains("login");
		assertThat(rules.ruleForPath("/api/v1/auth/me")).isEmpty();
	}

	@Test
	void misconfiguredRulesFailFast() {
		assertThatThrownBy(() -> new RateLimitRules(withRules(Map.of("logn", "3/30s"))))
				.hasMessageContaining("Unknown rate-limit rule");
		assertThatThrownBy(() -> new RateLimitRules(withRules(Map.of("login", "lots"))))
				.hasMessageContaining("Invalid rate-limit rule");
		assertThatThrownBy(() -> new RateLimitRules(withRules(Map.of("login", "0/1m"))))
				.hasMessageContaining("Invalid rate-limit rule");
	}

	private static IamProperties withRules(Map<String, String> rules) {
		IamProperties d = TestProperties.defaults();
		return new IamProperties(d.password(), d.lockout(), d.bootstrap(), d.jwt(), d.login(),
				d.tokens(), d.links(), d.mail(), d.authorization(), d.google(), new IamProperties.RateLimit(true, rules),
				new IamProperties.Cors(List.of()), d.refreshCookie(), d.maintenance());
	}
}
