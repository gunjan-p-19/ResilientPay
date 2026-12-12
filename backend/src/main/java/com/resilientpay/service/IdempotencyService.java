package com.resilientpay.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Atomic idempotency guard supporting distributed Redis SET NX EX
 * with a thread-safe in-memory fallback for zero-dependency local/test runs.
 */
@Service
public class IdempotencyService {

    private final StringRedisTemplate redisTemplate;
    private final boolean redisEnabled;
    private final long ttlSeconds;
    private final ConcurrentHashMap<String, Instant> localClaims = new ConcurrentHashMap<>();

    public IdempotencyService(
            StringRedisTemplate redisTemplate,
            @Value("${resilientpay.redis.enabled:false}") boolean redisEnabled,
            @Value("${resilientpay.idempotency-ttl-seconds:86400}") long ttlSeconds) {
        this.redisTemplate = redisTemplate;
        this.redisEnabled = redisEnabled;
        this.ttlSeconds = ttlSeconds;
    }

    public boolean tryClaim(String paymentIntentId) {
        String key = "resilientpay:intent:" + paymentIntentId;
        if (redisEnabled && redisTemplate != null) {
            Boolean claimed = redisTemplate.opsForValue().setIfAbsent(key, "CLAIMED", Duration.ofSeconds(ttlSeconds));
            return Boolean.TRUE.equals(claimed);
        }
        return localClaims.putIfAbsent(key, Instant.now()) == null;
    }

    public void releaseClaim(String paymentIntentId) {
        String key = "resilientpay:intent:" + paymentIntentId;
        if (redisEnabled && redisTemplate != null) {
            redisTemplate.delete(key);
        } else {
            localClaims.remove(key);
        }
    }
}
