package qyinm.ratelimiterbenchmark.ratelimiter;

import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.UUID;

public class NoLockSlidingWindowRateLimiter implements RateLimiter {

    private final StringRedisTemplate redisTemplate;
    private final int maxRequests;
    private final Duration windowSize;

    public NoLockSlidingWindowRateLimiter(StringRedisTemplate redisTemplate, int maxRequests, Duration windowSize) {
        this.redisTemplate = redisTemplate;
        this.maxRequests = maxRequests;
        this.windowSize = windowSize;
    }

    @Override
    public boolean tryAcquire(String key) {
        long now = System.currentTimeMillis();
        long windowStart = now - windowSize.toMillis();

        // 1. Clean up old entries
        redisTemplate.opsForZSet().removeRangeByScore(key, 0, windowStart);

        // 2. Count current entries (race condition: between count and add, other threads can also pass)
        Long count = redisTemplate.opsForZSet().zCard(key);

        // 3. If under limit, add current request
        if (count != null && count < maxRequests) {
            String member = now + ":" + UUID.randomUUID();
            redisTemplate.opsForZSet().add(key, member, now);
            return true;
        }

        return false;
    }

    @Override
    public String getName() {
        return "NoLock (Sliding Window Log)";
    }
}