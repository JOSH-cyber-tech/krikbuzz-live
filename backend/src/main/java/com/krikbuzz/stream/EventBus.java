package com.krikbuzz.stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every event goes through Redis, so all instances forward the same stream. The wire form is
 * "seq\n{json}", with seq 0 for events that are not balls. Each event is serialised once, here.
 */
@Component
public class EventBus {
    public static final String PREFIX = "krik:match:";
    private static final Logger log = LoggerFactory.getLogger(EventBus.class);

    private final StringRedisTemplate redis;
    private final JsonMapper json;

    EventBus(StringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    public void ball(String matchId, long seq, Object message) {
        send(matchId, seq, message);
    }

    public void event(String matchId, Object message) {
        send(matchId, 0, message);
    }

    private void send(String matchId, long seq, Object message) {
        try {
            redis.convertAndSend(PREFIX + matchId, seq + "\n" + json.writeValueAsString(message));
        } catch (RuntimeException e) {
            // The ball is already stored; sockets notice the gap on the next one and backfill from the database.
            log.warn("Could not publish to {}: {}", matchId, e.getMessage());
        }
    }
}
