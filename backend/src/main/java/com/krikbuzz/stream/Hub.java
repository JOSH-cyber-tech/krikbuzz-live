package com.krikbuzz.stream;

import com.krikbuzz.common.AppProps;
import com.krikbuzz.match.BallRepo;
import com.krikbuzz.match.MatchService;
import com.krikbuzz.summary.SummaryService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** This instance's sockets. */
@Component
public class Hub {
    private static final int PAGE = 500;
    private static final long SILENCE_LIMIT_MS = 45_000;

    private final Map<String, Set<ClientSession>> rooms = new ConcurrentHashMap<>();
    private final Map<String, ClientSession> sessions = new ConcurrentHashMap<>();
    private final Map<String, String> roomOf = new ConcurrentHashMap<>();
    private final BallRepo balls;
    private final MatchService matches;
    private final JsonMapper json;
    private final StringRedisTemplate redis;
    private final int queueSize;
    private final String instance = UUID.randomUUID().toString();

    Hub(BallRepo balls, MatchService matches, JsonMapper json, StringRedisTemplate redis, AppProps props) {
        this.balls = balls;
        this.matches = matches;
        this.json = json;
        this.redis = redis;
        this.queueSize = props.wsQueueSize();
    }

    void connect(WebSocketSession socket, String matchId, Long since) {
        // A client ahead of us (the database was reset) would otherwise never receive another ball.
        Long from = since == null ? null : Math.min(since, matches.require(matchId).lastSeq());
        var client = new ClientSession(socket, from, queueSize,
                after -> balls.after(matchId, after, PAGE).stream()
                        .map(b -> new ClientSession.Frame(b.seq(), new TextMessage(json.writeValueAsString(b))))
                        .toList(),
                () -> greeting(matchId));
        sessions.put(socket.getId(), client);
        roomOf.put(socket.getId(), matchId);
        rooms.computeIfAbsent(matchId, k -> ConcurrentHashMap.newKeySet()).add(client);
        announce(matchId);
        client.start();
    }

    /** The current scoreboard, and the latest innings summary for anyone who was away when it went out. */
    private List<TextMessage> greeting(String matchId) {
        var hello = new ArrayList<TextMessage>();
        hello.add(new TextMessage(json.writeValueAsString(matches.scoreboard(matchId))));
        String summary = redis.opsForValue().get(SummaryService.key(matchId));
        if (summary != null) hello.add(new TextMessage(summary));
        return hello;
    }

    void disconnect(WebSocketSession socket) {
        ClientSession client = sessions.remove(socket.getId());
        String room = roomOf.remove(socket.getId());
        if (client == null || room == null) return;
        rooms.getOrDefault(room, Set.of()).remove(client);
        client.kill(CloseStatus.NORMAL);
    }

    void heard(WebSocketSession socket) {
        ClientSession client = sessions.get(socket.getId());
        if (client != null) client.lastHeard = System.currentTimeMillis();
    }

    /** Fans out one published event. The same message object goes to every socket. */
    void dispatch(String matchId, String wire) {
        var room = rooms.get(matchId);
        if (room == null || room.isEmpty()) return;
        int split = wire.indexOf('\n');
        var frame = new ClientSession.Frame(Long.parseLong(wire.substring(0, split)),
                new TextMessage(wire.substring(split + 1)));
        for (ClientSession client : room) client.offer(frame);
    }

    @Scheduled(fixedRate = 15_000)
    void heartbeat() {
        long now = System.currentTimeMillis();
        var ping = new ClientSession.Frame(0, new PingMessage());
        for (ClientSession client : sessions.values()) {
            if (now - client.lastHeard > SILENCE_LIMIT_MS) client.kill(CloseStatus.GOING_AWAY);
            else client.offer(ping);
        }
    }

    @Scheduled(fixedRate = 3_000)
    void announceAll() {
        rooms.forEach((match, room) -> {
            if (!room.isEmpty()) announce(match);
        });
    }

    private void announce(String matchId) {
        String key = "krik:fans:" + matchId;
        redis.opsForZSet().add(key, instance, System.currentTimeMillis() + 10_000);
        redis.expire(key, java.time.Duration.ofSeconds(30));
    }

    /** Whether any instance has someone watching. */
    public boolean fansConnected(String matchId) {
        Long n = redis.opsForZSet().count("krik:fans:" + matchId, System.currentTimeMillis(), Double.MAX_VALUE);
        return n != null && n > 0;
    }
}
