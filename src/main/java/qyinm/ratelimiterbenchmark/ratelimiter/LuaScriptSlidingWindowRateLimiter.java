package qyinm.ratelimiterbenchmark.ratelimiter;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

public class LuaScriptSlidingWindowRateLimiter implements RateLimiter {

    private final StringRedisTemplate redisTemplate;
    private final DefaultRedisScript<Long> script;
    private final int maxRequests;
    private final Duration windowSize;

    public LuaScriptSlidingWindowRateLimiter(StringRedisTemplate redisTemplate,
                                              DefaultRedisScript<Long> script,
                                              int maxRequests,
                                              Duration windowSize) {
        this.redisTemplate = redisTemplate;
        this.script = script;
        this.maxRequests = maxRequests;
        this.windowSize = windowSize;
    }

    @Override
    public boolean tryAcquire(String key) {
        Long result = redisTemplate.execute(
                script,
                List.of(key),
                String.valueOf(maxRequests),
                String.valueOf(windowSize.toMillis()),
                String.valueOf(System.currentTimeMillis()),
                UUID.randomUUID().toString()
        );
        return result != null && result == 1L;
    }

    @Override
    public String getName() {
        return "Lua Script (Sliding Window Log)";
    }
}
