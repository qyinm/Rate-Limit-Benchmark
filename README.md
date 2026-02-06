# Rate Limiter Benchmark

[한국어](README_ko.md)

Benchmarks concurrency control strategies for rate limiting in a distributed environment.

Compares 4 concurrency approaches based on the Sliding Window Log algorithm.

| Strategy | Concurrency Control | Characteristics |
|---|---|---|
| NoLock | None | Race condition occurs (intentional) |
| Distributed Lock | Redis distributed lock (`SET NX`) | Accurate but slow |
| Lua Script | Redis Lua script atomic execution | Accurate and fast |
| ZSET + MULTI | Redis transaction (`MULTI/EXEC`) | Accurate, denied requests leave entries |

## Requirements

- JDK 21+
- Docker

## Run Tests

```bash
# 1. Start Redis
docker compose up -d

# 2. Run benchmark test
./gradlew test --tests "qyinm.ratelimiterbenchmark.RateLimiterBenchmarkTest"
```

## Example Results

```
=== Rate Limiter Benchmark (Sliding Window Log) ===
Config: 100 max requests, 200 concurrent requests, 10s window

+------------------------------------------+----------+----------+--------------+----------------+
| Strategy                                 | Allowed  | Denied   | Time (ms)    | Throughput/s   |
+------------------------------------------+----------+----------+--------------+----------------+
| NoLock (Sliding Window Log)              | 200      | 0        |      73.90   |         2706   |
| Distributed Lock (Sliding Window Log)    | 100      | 100      |    1598.13   |          125   |
| Lua Script (Sliding Window Log)          | 100      | 100      |      43.29   |         4620   |
| ZSET + MULTI (Sliding Window Log)        | 100      | 100      |     100.64   |         1987   |
+------------------------------------------+----------+----------+--------------+----------------+
```

- **NoLock**: Other threads interleave between ZCARD and ZADD, allowing over 100 requests
- **Distributed Lock**: Accurate, but slowest due to spin-wait serialization
- **Lua Script**: Atomic execution on Redis single thread — accurate and fastest
- **ZSET + MULTI**: Atomic via transaction, slower than Lua

Test results are also available at `build/reports/tests/test/index.html`.
