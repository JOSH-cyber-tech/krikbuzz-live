package com.krikbuzz;

import com.krikbuzz.match.MatchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.http.WebSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

class WebSocketTest extends IntegrationTest {
    @Autowired
    MatchService matches;

    private record Client(WebSocket socket, BlockingQueue<String> inbox) {}

    private Client connect(String query) {
        var inbox = new LinkedBlockingQueue<String>();
        var socket = http.newWebSocketBuilder().buildAsync(URI.create("ws://localhost:" + port + "/ws?" + query),
                new WebSocket.Listener() {
                    final StringBuilder part = new StringBuilder();

                    @Override
                    public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
                        part.append(data);
                        if (last) {
                            inbox.add(part.toString());
                            part.setLength(0);
                        }
                        ws.request(1);
                        return null;
                    }
                }).join();
        return new Client(socket, inbox);
    }

    private JsonNode next(Client c) throws InterruptedException {
        String s = c.inbox.poll(5, TimeUnit.SECONDS);
        return s == null ? null : json.readTree(s);
    }

    @Test
    void aClientThatKeepsDisconnectingGetsEverySeqExactlyOnceInOrder() throws Exception {
        String m = newMatch();
        int total = 1200;
        for (int i = 0; i < 600; i++) matches.bowl(m); // more than one replay page
        var writer = Thread.ofVirtual().start(() -> {
            for (int i = 600; i < total; i++) {
                matches.bowl(m);
                if (i % 3 == 0) sleep(3);
            }
        });
        var seen = new ArrayList<Long>();
        var random = new Random(1);
        long last = 0;
        int connections = 0;
        while (last < total && connections < 500) {
            var c = connect("matchId=" + m + "&since=" + last);
            connections++;
            int take = 1 + random.nextInt(150);
            while (take > 0 && last < total) {
                JsonNode msg = next(c);
                assertThat(msg).as("stalled after seq %s", last).isNotNull();
                if (!msg.get("type").asString().equals("ball")) {
                    assertThat(msg.has("seq")).isFalse();
                    continue;
                }
                last = msg.get("seq").asLong();
                seen.add(last);
                take--;
            }
            c.socket.abort();
        }
        writer.join();
        assertThat(connections).isGreaterThan(5);
        assertThat(seen).containsExactlyElementsOf(LongStream.rangeClosed(1, total).boxed().toList());
    }

    @Test
    void withoutSinceOnlyLiveEventsArrive() throws Exception {
        String m = newMatch();
        for (int i = 0; i < 5; i++) matches.bowl(m);
        var c = connect("matchId=" + m);
        assertThat(next(c).get("type").asString()).isEqualTo("scoreboard");
        matches.bowl(m);
        var ball = next(c);
        assertThat(ball.get("type").asString()).isEqualTo("ball");
        assertThat(ball.get("seq").asLong()).isEqualTo(6);
        c.socket.abort();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
