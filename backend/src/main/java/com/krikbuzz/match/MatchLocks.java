package com.krikbuzz.match;

import com.krikbuzz.common.ApiException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * One writer per match. The in-process lock keeps this instance's threads in line; the Redis lease does the same
 * across instances. The database row lock in MatchService is the backstop if a lease ever expires early.
 */
@Component
public class MatchLocks {
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) end return 0", Long.class);
    private static final Duration LEASE = Duration.ofSeconds(10), WAIT = Duration.ofSeconds(8);

    private final Map<String, ReentrantLock> local = new ConcurrentHashMap<>();
    private final StringRedisTemplate redis;

    MatchLocks(StringRedisTemplate redis) {
        this.redis = redis;
    }

    <T> T read(String matchId, Supplier<T> body) {
        var lock = local.computeIfAbsent(matchId, k -> new ReentrantLock(true));
        lock.lock();
        try {
            return body.get();
        } finally {
            lock.unlock();
        }
    }

    public <T> T write(String matchId, Supplier<T> body) {
        return read(matchId, () -> {
            String key = "krik:write:" + matchId, token = UUID.randomUUID().toString();
            long deadline = System.nanoTime() + WAIT.toNanos();
            while (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, LEASE))) {
                if (System.nanoTime() > deadline) {
                    throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The match is busy, try again");
                }
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }
            try {
                return body.get();
            } finally {
                redis.execute(RELEASE, List.of(key), token);
            }
        });
    }
}
