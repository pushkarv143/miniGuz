package com.miniGaj.com.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.File;
import java.net.Socket;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.miniGaj.com.iam.ratelimit.InMemoryRateLimiter;
import com.miniGaj.com.iam.ratelimit.RateLimiter;
import com.miniGaj.com.iam.security.AccessProfileBroadcaster;
import com.miniGaj.com.iam.security.AccessProfileService;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/**
 * Phase 13: several instances share rate limits and permission-cache invalidations
 * through Redis. Starts the locally installed redis-server on a spare port; skipped
 * when Redis is not installed.
 */
class RedisPlatformIntegrationTest extends IamIntegrationTest {

	private static final int PORT = 6390;
	private static final String[] CANDIDATES = { "C:/Program Files/Redis/redis-server.exe", "/usr/bin/redis-server",
			"/usr/local/bin/redis-server", "/opt/homebrew/bin/redis-server" };
	private static Process redis;

	@BeforeAll
	static void startRedis() throws Exception {
		String exe = null;
		for (String candidate : CANDIDATES) {
			if (new File(candidate).canExecute()) {
				exe = candidate;
				break;
			}
		}
		Assumptions.assumeTrue(exe != null, "redis-server not installed");
		// A config file works on every Redis version (old Windows ports reject command-line options).
		java.nio.file.Path dir = java.nio.file.Files.createDirectories(java.nio.file.Path.of("target", "redis-test"));
		java.nio.file.Path conf = dir.resolve("redis.conf");
		java.nio.file.Files.writeString(conf, "port " + PORT + "\nbind 127.0.0.1\nappendonly no\n");
		redis = new ProcessBuilder(exe, conf.toAbsolutePath().toString()).directory(dir.toFile())
				.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
		await().atMost(Duration.ofSeconds(10)).until(() -> {
			try (Socket ignored = new Socket("127.0.0.1", PORT)) {
				return true;
			} catch (Exception e) {
				return false;
			}
		});
	}

	@AfterAll
	static void stopRedis() throws Exception {
		if (redis != null) {
			redis.destroy();
			redis.waitFor(5, TimeUnit.SECONDS);
		}
	}

	@DynamicPropertySource
	static void redisProperties(DynamicPropertyRegistry registry) {
		registry.add("platform.redis.enabled", () -> "true");
		registry.add("spring.data.redis.host", () -> "127.0.0.1");
		registry.add("spring.data.redis.port", () -> String.valueOf(PORT));
	}

	@Autowired private RateLimiter rateLimiter;
	@Autowired private InMemoryRateLimiter localLimiter;
	@Autowired private StringRedisTemplate redisTemplate;
	@Autowired private AccessProfileBroadcaster broadcaster;
	@Autowired private AccessProfileService profiles;

	@Test
	void rateLimitCountersAreShared() {
		assertThat(rateLimiter).isNotSameAs(localLimiter);
		RateLimiter.Limit limit = new RateLimiter.Limit(2, Duration.ofMinutes(1));
		String key = "test:" + System.nanoTime();

		assertThat(rateLimiter.tryAcquire(key, limit).allowed()).isTrue();
		assertThat(rateLimiter.tryAcquire(key, limit).allowed()).isTrue();
		RateLimiter.Decision third = rateLimiter.tryAcquire(key, limit);
		assertThat(third.allowed()).isFalse();
		assertThat(third.retryAfter()).isPositive().isLessThanOrEqualTo(Duration.ofMinutes(1));
		// The counter lives in Redis, where every instance sees it.
		assertThat(redisTemplate.opsForValue().get("rl:" + key)).isEqualTo("3");
	}

	@Test
	void permissionChangesReachEveryInstance() throws Exception {
		createBackOfficeUser("agent@company.com", "SALES_AGENT", false);
		Long id = userRepository.findByEmailIgnoreCase("agent@company.com").orElseThrow().getId();
		assertThat(profiles.get(id).has("LEAD_VIEW")).isTrue();

		// Another instance changes the user's access directly in the database and broadcasts.
		jdbc.update("delete from mg_spe_test.user_roles where user_id = ?", id);
		assertThat(profiles.get(id).has("LEAD_VIEW")).isTrue(); // still cached here
		broadcaster.publish(String.valueOf(id));

		await().atMost(Duration.ofSeconds(5)).until(() -> !profiles.get(id).has("LEAD_VIEW"));
	}
}
