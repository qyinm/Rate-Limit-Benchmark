# Rate Limiter Benchmark

[English](README.md)

분산 환경에서의 처리율 제한 장치(Rate Limiter) 동시성 처리 전략을 벤치마크합니다.

Sliding Window Log 알고리즘을 기반으로 4가지 동시성 제어 방식을 비교합니다.

| Strategy | 동시성 제어 | 특징 |
|---|---|---|
| NoLock | 없음 | Race condition 발생 (의도적) |
| Distributed Lock | Redis 분산 락 (`SET NX`) | 정확하지만 느림 |
| Lua Script | Redis Lua 스크립트 원자 실행 | 정확하고 빠름 |
| ZSET + MULTI | Redis 트랜잭션 (`MULTI/EXEC`) | 정확, 거부된 요청도 엔트리 남음 |

## 요구사항

- JDK 21+
- Docker

## 테스트 실행

```bash
# 1. Redis 실행
docker compose up -d

# 2. 벤치마크 테스트 실행
./gradlew test --tests "qyinm.ratelimiterbenchmark.RateLimiterBenchmarkTest"
```

## 결과 예시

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

- **NoLock**: ZCARD와 ZADD 사이에 다른 쓰레드가 끼어들어 100개 이상 허용됨
- **Distributed Lock**: 정확하지만 spin-wait 직렬 처리로 가장 느림
- **Lua Script**: Redis 싱글 쓰레드에서 원자 실행되어 정확하고 가장 빠름
- **ZSET + MULTI**: 트랜잭션으로 원자 실행, Lua보다는 느림

테스트 결과는 `build/reports/tests/test/index.html`에서도 확인할 수 있습니다.
