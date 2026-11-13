package com.miniGaj.com.common.redis;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import com.miniGaj.com.iam.ratelimit.InMemoryRateLimiter;
import com.miniGaj.com.iam.ratelimit.RateLimiter;
import com.miniGaj.com.iam.security.AccessProfileBroadcaster;
import com.miniGaj.com.iam.security.AccessProfileService;

import lombok.extern.slf4j.Slf4j;

/**
 * Shared state for running several instances behind a load balancer
 * ({@code platform.redis.enabled=true}):
 * <ul>
 * <li>rate-limit counters live in Redis, so a limit means the same on every node;</li>
 * <li>permission-cache invalidations are broadcast, so a revoked permission stops
 * working on every node at once, not after the cache TTL.</li>
 * </ul>
 * With the flag off (default, single instance) nothing here exists and nothing
 * connects to Redis.
 */
@Slf4j
@Configuration
@ConditionalOnProperty(name = "platform.redis.enabled", havingValue = "true")
public class RedisPlatformConfig {

	static final String INVALIDATION_CHANNEL = "minigaj:access-profile-invalidation";

	/**
	 * Fixed window per key: INCR, set the expiry on the first hit, and repair a key
	 * that lost its expiry (crash between the two calls) so it can never block forever.
	 * Plain commands only, so any Redis version works.
	 */
	@Bean
	@Primary
	RateLimiter redisRateLimiter(StringRedisTemplate redis, InMemoryRateLimiter fallback) {
		return (key, limit) -> {
			try {
				String redisKey = "rl:" + key;
				long windowSeconds = Math.max(1, limit.window().toSeconds());
				Long count = redis.opsForValue().increment(redisKey);
				if (count != null && count == 1) {
					redis.expire(redisKey, windowSeconds, TimeUnit.SECONDS);
				}
				Long ttl = redis.getExpire(redisKey, TimeUnit.SECONDS);
				if (ttl == null || ttl < 0) {
					redis.expire(redisKey, windowSeconds, TimeUnit.SECONDS);
					ttl = windowSeconds;
				}
				return count != null && count <= limit.permits() ? new RateLimiter.Decision(true, Duration.ZERO)
						: new RateLimiter.Decision(false, Duration.ofSeconds(Math.max(1, ttl)));
			} catch (RuntimeException e) {
				// Redis down: keep limiting per instance rather than failing every request.
				log.warn("Redis rate limiter unavailable ({}); using the local limiter", e.getMessage());
				return fallback.tryAcquire(key, limit);
			}
		};
	}

	@Bean
	AccessProfileBroadcaster redisAccessProfileBroadcaster(StringRedisTemplate redis) {
		return what -> {
			try {
				redis.convertAndSend(INVALIDATION_CHANNEL, what);
			} catch (RuntimeException e) {
				// Other nodes fall back to the cache TTL (authorization.cache-ttl).
				log.warn("Could not broadcast access-profile invalidation: {}", e.getMessage());
			}
		};
	}

	@Bean
	RedisMessageListenerContainer accessProfileInvalidationListener(RedisConnectionFactory connectionFactory,
			AccessProfileService accessProfileService) {
		RedisMessageListenerContainer container = new RedisMessageListenerContainer();
		container.setConnectionFactory(connectionFactory);
		container.addMessageListener((message, pattern) -> accessProfileService.invalidateLocal(new String(message.getBody())),
				new ChannelTopic(INVALIDATION_CHANNEL));
		return container;
	}
}
