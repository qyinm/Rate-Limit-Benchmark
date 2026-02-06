package qyinm.ratelimiterbenchmark.ratelimiter;

import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.UUID;

public class LockSlidingWindowRateLimiter implements RateLimiter {

    private final StringRedisTemplate redisTemplate;
    private final int maxRequests;
    private final Duration windowSize;
    private static final Duration LOCK_TTL = Duration.ofSeconds(2);
    private static final long SPIN_WAIT_MS = 5;
    private static final long LOCK_TIMEOUT_MS = 10000;

    public LockSlidingWindowRateLimiter(StringRedisTemplate redisTemplate, int maxRequests, Duration windowSize) {
        this.redisTemplate = redisTemplate;
        this.maxRequests = maxRequests;
        this.windowSize = windowSize;
    }

    @Override
    public boolean tryAcquire(String key) {
        String lockKey = key + ":lock";
        long deadline = System.currentTimeMillis() + LOCK_TIMEOUT_MS;

        while (System.currentTimeMillis() < deadline) {
            Boolean acquired = redisTemplate.opsForValue().setIfAbsent(lockKey, "1", LOCK_TTL);
            if (Boolean.TRUE.equals(acquired)) {
                try {
                    return doSlidingWindowLog(key);
                } finally {
                    redisTemplate.delete(lockKey);
                }
            }
            try {
                Thread.sleep(SPIN_WAIT_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return false; // lock timeout
    }

    private boolean doSlidingWindowLog(String key) {
        long now = System.currentTimeMillis();
        long windowStart = now - windowSize.toMillis();

        // 1. Clean up old entries
        redisTemplate.opsForZSet().removeRangeByScore(key, 0, windowStart);

        // 2. Count current entries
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
        return "Distributed Lock (Sliding Window Log)";
    }
}
