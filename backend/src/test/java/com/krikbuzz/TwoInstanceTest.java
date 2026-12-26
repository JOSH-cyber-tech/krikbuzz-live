package com.krikbuzz;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.boot.web.server.context.WebServerApplicationContext;

import java.net.URI;
import java.net.http.WebSocket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/** A second backend in the same JVM, sharing only Postgres and Redis with the first. */
class TwoInstanceTest extends IntegrationTest {
    private List<Long> watch(int onPort, String match, List<WebSocket> sockets) {
        var seqs = new CopyOnWriteArrayList<Long>();
        sockets.add(http.newWebSocketBuilder().buildAsync(URI.create("ws://localhost:" + onPort + "/ws?matchId=" + match + "&since=0"),
                new WebSocket.Listener() {
                    final StringBuilder part = new StringBuilder();

                    @Override
                    public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
                        part.append(data);
                        if (last) {
                            var message = json.readTree(part.toString());
                            if (message.get("type").asString().equals("ball")) seqs.add(message.get("seq").asLong());
                            part.setLength(0);
                        }
                        ws.request(1);
                        return null;
                    }
                }).join());
        return seqs;
    }

    @Test
    void aFanOnEachInstanceReceivesEveryBallWhileBothBowl() throws Exception {
        try (ConfigurableApplicationContext second = new SpringApplicationBuilder(KrikbuzzApplication.class)
                .profiles("test").properties("server.port=0").run("--server.port=0")) {
            int otherPort = ((WebServerApplicationContext) second).getWebServer().getPort();
            String m = newMatch(), admin = adminToken();
            var sockets = new java.util.ArrayList<WebSocket>();
            var onFirst = watch(port, m, sockets);
            var onSecond = watch(otherPort, m, sockets);

            // Admin simulate hits both instances at once: the distributed lock keeps one writer.
            var here = Thread.ofVirtual().start(() -> call("POST", "/api/matches/" + m + "/simulate", Map.of("balls", 100), admin));
            var there = http.sendAsync(java.net.http.HttpRequest.newBuilder(
                            URI.create("http://localhost:" + otherPort + "/api/matches/" + m + "/simulate"))
                    .header("Authorization", "Bearer " + admin).header("Content-Type", "application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"balls\":100}")).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            here.join();
            assertThat(there.get().statusCode()).isEqualTo(200);

            for (int i = 0; i < 200 && (onFirst.size() < 200 || onSecond.size() < 200); i++) Thread.sleep(25);
            var all = LongStream.rangeClosed(1, 200).boxed().toList();
            assertThat(onFirst).containsExactlyElementsOf(all);
            assertThat(onSecond).containsExactlyElementsOf(all);
            sockets.forEach(WebSocket::abort);
        }
    }
}
