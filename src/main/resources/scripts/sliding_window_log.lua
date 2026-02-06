-- Sliding Window Log Rate Limiter - Atomic Lua Script
-- KEYS[1] = rate limiter key (sorted set)
-- ARGV[1] = max requests
-- ARGV[2] = window size (milliseconds)
-- ARGV[3] = current timestamp (milliseconds)
-- ARGV[4] = unique request ID
-- Returns: 1 if allowed, 0 if denied

local key = KEYS[1]
local max_requests = tonumber(ARGV[1])
local window_ms = tonumber(ARGV[2])
local now = tonumber(ARGV[3])
local request_id = ARGV[4]
local window_start = now - window_ms

-- 1. Clean up old entries
redis.call("ZREMRANGEBYSCORE", key, 0, window_start)

-- 2. Count current entries
local count = redis.call("ZCARD", key)

-- 3. If under limit, add and allow
if count < max_requests then
    local member = now .. ":" .. request_id
    redis.call("ZADD", key, now, member)
    redis.call("EXPIRE", key, math.ceil(window_ms / 1000) + 1)
    return 1
end

return 0
