package com.nexchat.security;

import com.nexchat.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class RateLimitService {

    private final StringRedisTemplate redisTemplate;
    private final Map<String, LocalWindow> fallbackWindows = new ConcurrentHashMap<>();
    private volatile long redisRetryAfterMs = 0L;

    public RateLimitService(@Autowired(required = false) StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void checkLimit(String key, long maxRequests, Duration window) {
        boolean useRedis = redisTemplate != null && System.currentTimeMillis() >= redisRetryAfterMs;
        boolean allowed = useRedis
                ? checkRedis(key, maxRequests, window)
                : checkLocal(key, maxRequests, window);
        if (!allowed) {
            throw ApiException.tooManyRequests("RATE_LIMIT_EXCEEDED", "Too many requests. Please slow down.");
        }
    }

    private boolean checkRedis(String key, long maxRequests, Duration window) {
        try {
            String redisKey = "rl:" + key;
            Long count = redisTemplate.opsForValue().increment(redisKey);
            if (count != null && count == 1L) {
                redisTemplate.expire(redisKey, window);
            }
            return count == null || count <= maxRequests;
        } catch (Exception e) {
            // Back off for 30s so deployments without Redis stay fast
            redisRetryAfterMs = System.currentTimeMillis() + 30_000L;
            return checkLocal(key, maxRequests, window);
        }
    }

    private boolean checkLocal(String key, long maxRequests, Duration window) {
        long now = Instant.now().toEpochMilli();
        long windowMs = window.toMillis();
        LocalWindow lw = fallbackWindows.compute(key, (k, existing) -> {
            if (existing == null || now - existing.startMs >= windowMs) {
                return new LocalWindow(now, new AtomicLong(1));
            }
            existing.count.incrementAndGet();
            return existing;
        });
        return lw.count.get() <= maxRequests;
    }

    private record LocalWindow(long startMs, AtomicLong count) {}
}
