package qyinm.ratelimiterbenchmark.ratelimiter;

public interface RateLimiter {
    boolean tryAcquire(String key);
    String getName();
}
