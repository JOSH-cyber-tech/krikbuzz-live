package com.krikbuzz.llm;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class HttpLlmClientTest {
    private final AtomicInteger calls = new AtomicInteger();
    private volatile int failures;
    private HttpServer server;
    private LlmClient client;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            boolean fail = calls.incrementAndGet() <= failures;
            byte[] body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"ok\"}]}}]}".getBytes();
            exchange.sendResponseHeaders(fail ? 503 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        client = new HttpLlmClient.Gemini(JsonMapper.builder().build(),
                "http://127.0.0.1:" + server.getAddress().getPort(), "m", "test-key");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void retriesOnceWhenTheProviderIsOverloaded() {
        failures = 1;
        assertThat(client.complete("s", "d", null, Duration.ofSeconds(3))).contains("ok");
        assertThat(calls).hasValue(2);
    }

    @Test
    void givesUpAfterTheSecondFailure() {
        failures = 5;
        assertThat(client.complete("s", "d", null, Duration.ofSeconds(3))).isEmpty();
        assertThat(calls).hasValue(2);
    }
}
