package com.krikbuzz.chat;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/** Sliding window kept in Redis, on Redis's clock so two instances agree. */
@Component
public class RateLimiter {
    private static final DefaultRedisScript<Long> SCRIPT = new DefaultRedisScript<>("""
            local t = redis.call('time')
            local now = t[1] * 1000 + math.floor(t[2] / 1000)
            redis.call('zremrangebyscore', KEYS[1], 0, now - tonumber(ARGV[1]))
            if redis.call('zcard', KEYS[1]) >= tonumber(ARGV[2]) then return 0 end
            redis.call('zadd', KEYS[1], now, ARGV[3])
            redis.call('pexpire', KEYS[1], ARGV[1])
            return 1""", Long.class);

    private final StringRedisTemplate redis;

    RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Whether the window is already full, without using a slot. */
    public boolean exhausted(String key, int limit, long windowMillis) {
        Long n = redis.opsForZSet().count("krik:rate:" + key, System.currentTimeMillis() - windowMillis, Double.MAX_VALUE);
        return n != null && n >= limit;
    }

    public boolean allow(String key, int limit, long windowMillis) {
        return Long.valueOf(1).equals(redis.execute(SCRIPT, List.of("krik:rate:" + key),
                String.valueOf(windowMillis), String.valueOf(limit), UUID.randomUUID().toString()));
    }
}
