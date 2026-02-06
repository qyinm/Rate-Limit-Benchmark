package qyinm.ratelimiterbenchmark.ratelimiter;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

public class ZSetSlidingWindowRateLimiter implements RateLimiter {

    private final StringRedisTemplate redisTemplate;
    private final int maxRequests;
    private final Duration windowSize;

    public ZSetSlidingWindowRateLimiter(StringRedisTemplate redisTemplate, int maxRequests, Duration windowSize) {
        this.redisTemplate = redisTemplate;
        this.maxRequests = maxRequests;
        this.windowSize = windowSize;
    }

    @Override
    public boolean tryAcquire(String key) {
        long now = System.currentTimeMillis();
        long windowStart = now - windowSize.toMillis();
        String member = now + ":" + UUID.randomUUID();

        List<Object> results = redisTemplate.execute(new SessionCallback<>() {
            @Override
            @SuppressWarnings("unchecked")
            public List<Object> execute(RedisOperations operations) throws DataAccessException {
                operations.multi();
                ZSetOperations<String, String> zSetOps = operations.opsForZSet();
                // 1. Remove entries outside the window
                zSetOps.removeRangeByScore(key, 0, windowStart);
                // 2. Add current request (score = timestamp)
                zSetOps.add(key, member, now);
                // 3. Count entries in current window
                zSetOps.zCard(key);
                // 4. Set TTL
                operations.expire(key, Duration.ofSeconds(windowSize.getSeconds() + 1));
                return operations.exec();
            }
        });

        if (results == null || results.size() < 3) {
            return false;
        }

        // ZCARD result is the 3rd command (index 2)
        Long currentCount = (Long) results.get(2);
        return currentCount != null && currentCount <= maxRequests;
    }

    @Override
    public String getName() {
        return "ZSET + MULTI (Sliding Window Log)";
    }
}
