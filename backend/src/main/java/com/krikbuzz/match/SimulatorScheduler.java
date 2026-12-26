package com.krikbuzz.match;

import com.krikbuzz.common.AppProps;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Exactly one instance runs the simulator: whoever holds the Redis lease. The lease is renewed on its own thread
 * and expires within two seconds if the holder dies; the next instance then bowls at once.
 */
@Component
public class SimulatorScheduler {
    private static final Logger log = LoggerFactory.getLogger(SimulatorScheduler.class);
    private static final String KEY = "krik:leader";
    private static final Duration LEASE = Duration.ofSeconds(2);
    private static final DefaultRedisScript<Long> RENEW = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('pexpire', KEYS[1], ARGV[2]) end return 0", Long.class);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) end return 0", Long.class);

    private final StringRedisTemplate redis;
    private final MatchService matches;
    private final String instance = UUID.randomUUID().toString();
    private final ScheduledExecutorService threads;
    private volatile boolean leader;
    private volatile long nextBallAt;
    private final long tickMs;

    SimulatorScheduler(StringRedisTemplate redis, MatchService matches, AppProps props) {
        this.redis = redis;
        this.matches = matches;
        this.tickMs = props.tickMs();
        if (!props.simulatorEnabled()) {
            threads = null;
            return;
        }
        threads = Executors.newScheduledThreadPool(2);
        threads.scheduleWithFixedDelay(this::elect, 0, 400, TimeUnit.MILLISECONDS);
        threads.scheduleWithFixedDelay(this::tick, 100, 50, TimeUnit.MILLISECONDS);
    }

    private void elect() {
        try {
            boolean mine = Long.valueOf(1).equals(redis.execute(RENEW, List.of(KEY), instance, String.valueOf(LEASE.toMillis())))
                    || Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(KEY, instance, LEASE));
            if (mine != leader) log.info(mine ? "This instance now runs the simulator" : "Simulator lease lost");
            if (mine && !leader) nextBallAt = 0;
            leader = mine;
        } catch (RuntimeException e) {
            leader = false;
            log.warn("Leader election failed: {}", e.getMessage());
        }
    }

    private void tick() {
        if (!leader || System.currentTimeMillis() < nextBallAt) return;
        // Keep a steady beat; after a pause, start again from now instead of catching up in a burst.
        long now = System.currentTimeMillis();
        nextBallAt = now - nextBallAt < tickMs ? nextBallAt + tickMs : now + tickMs;
        try {
            for (var m : matches.matches()) {
                if (m.id().equals("demo")) matches.bowl(m.id());
            }
        } catch (RuntimeException e) {
            log.warn("Tick failed: {}", e.getMessage());
        }
    }

    @PreDestroy
    void stop() {
        if (threads == null) return;
        threads.shutdownNow();
        if (leader) redis.execute(RELEASE, List.of(KEY), instance);
    }
}
