package qyinm.ratelimiterbenchmark;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import qyinm.ratelimiterbenchmark.ratelimiter.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class RateLimiterBenchmarkTest {

    @Autowired
    private StringRedisTemplate redisTemplate;

    private static final int MAX_REQUESTS = 100;
    private static final Duration WINDOW_SIZE = Duration.ofSeconds(10);
    private static final int CONCURRENT_REQUESTS = 200;

    @BeforeEach
    void setUp() {
        // Flush all keys before each test
        redisTemplate.getConnectionFactory().getConnection().serverCommands().flushAll();
    }

    @Test
    void benchmarkAllStrategies() throws Exception {
        List<RateLimiter> limiters = createAllLimiters();
        List<BenchmarkResult> results = new ArrayList<>();

        System.out.println("\n=== Rate Limiter Benchmark (Sliding Window Log) ===");
        System.out.println("Config: " + MAX_REQUESTS + " max requests, " + CONCURRENT_REQUESTS + " concurrent requests, " + WINDOW_SIZE.getSeconds() + "s window\n");

        for (RateLimiter limiter : limiters) {
            // Clean Redis before each strategy
            redisTemplate.getConnectionFactory().getConnection().serverCommands().flushAll();

            BenchmarkResult result = runBenchmark(limiter);
            results.add(result);
        }

        printResults(results);

        // Verify: NoLock should over-permit (race condition)
        BenchmarkResult noLockResult = results.stream()
                .filter(r -> r.name.contains("NoLock"))
                .findFirst().orElseThrow();
        assertThat(noLockResult.allowed)
                .as("NoLock should over-permit due to race condition")
                .isGreaterThan(MAX_REQUESTS);

        // Verify: Lock, Lua, ZSET should permit exactly MAX_REQUESTS
        for (BenchmarkResult result : results) {
            if (!result.name.contains("NoLock")) {
                assertThat(result.allowed)
                        .as(result.name + " should permit exactly " + MAX_REQUESTS)
                        .isEqualTo(MAX_REQUESTS);
            }
        }
    }

    private List<RateLimiter> createAllLimiters() {
        DefaultRedisScript<Long> luaScript = new DefaultRedisScript<>();
        luaScript.setScriptSource(new ResourceScriptSource(new ClassPathResource("scripts/sliding_window_log.lua")));
        luaScript.setResultType(Long.class);

        return List.of(
                new NoLockSlidingWindowRateLimiter(redisTemplate, MAX_REQUESTS, WINDOW_SIZE),
                new LockSlidingWindowRateLimiter(redisTemplate, MAX_REQUESTS, WINDOW_SIZE),
                new LuaScriptSlidingWindowRateLimiter(redisTemplate, luaScript, MAX_REQUESTS, WINDOW_SIZE),
                new ZSetSlidingWindowRateLimiter(redisTemplate, MAX_REQUESTS, WINDOW_SIZE)
        );
    }

    private BenchmarkResult runBenchmark(RateLimiter limiter) throws InterruptedException {
        String key = "bench:" + limiter.getName();
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        CountDownLatch readyLatch = new CountDownLatch(CONCURRENT_REQUESTS);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(CONCURRENT_REQUESTS);
        AtomicInteger allowed = new AtomicInteger(0);
        AtomicInteger denied = new AtomicInteger(0);

        for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    // Wait until all threads are ready
                    startLatch.await();
                    if (limiter.tryAcquire(key)) {
                        allowed.incrementAndGet();
                    } else {
                        denied.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        // Wait for all threads to be ready
        readyLatch.await();

        // Start all threads simultaneously
        long startTime = System.nanoTime();
        startLatch.countDown();

        // Wait for all threads to finish
        doneLatch.await();
        long elapsed = System.nanoTime() - startTime;

        executor.shutdown();

        double elapsedMs = elapsed / 1_000_000.0;
        double throughput = CONCURRENT_REQUESTS / (elapsedMs / 1000.0);

        return new BenchmarkResult(limiter.getName(), allowed.get(), denied.get(), elapsedMs, throughput);
    }

    private void printResults(List<BenchmarkResult> results) {
        String separator = "+" + "-".repeat(42) + "+" + "-".repeat(10) + "+" + "-".repeat(10) + "+" + "-".repeat(14) + "+" + "-".repeat(16) + "+";
        String header = String.format("| %-40s | %-8s | %-8s | %-12s | %-14s |",
                "Strategy", "Allowed", "Denied", "Time (ms)", "Throughput/s");

        System.out.println("\n" + separator);
        System.out.println(header);
        System.out.println(separator);

        for (BenchmarkResult r : results) {
            System.out.printf("| %-40s | %-8d | %-8d | %10.2f   | %12.0f   |%n",
                    r.name, r.allowed, r.denied, r.elapsedMs, r.throughput);
        }

        System.out.println(separator + "\n");
    }

    record BenchmarkResult(String name, int allowed, int denied, double elapsedMs, double throughput) {}
}
