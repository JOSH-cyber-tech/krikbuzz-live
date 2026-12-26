package com.krikbuzz.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Shared plumbing: a hard deadline, and a pause after the provider says the quota is used up. */
abstract class HttpLlmClient implements LlmClient {
    private static final Logger log = LoggerFactory.getLogger(HttpLlmClient.class);
    private static final Duration QUOTA_PAUSE = Duration.ofSeconds(60);

    protected final JsonMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private volatile long pausedUntil;

    HttpLlmClient(JsonMapper json) {
        this.json = json;
    }

    protected abstract HttpRequest.Builder request(String system, String data, Map<String, Object> schema);

    protected abstract String text(JsonNode response);

    private HttpResponse<String> send(String system, String data, Map<String, Object> schema, long deadline)
            throws Exception {
        long left = deadline - System.nanoTime();
        if (left <= 0) throw new TimeoutException();
        var future = http.sendAsync(request(system, data, schema).timeout(Duration.ofNanos(left)).build(),
                HttpResponse.BodyHandlers.ofString());
        try {
            // The request timeout does not cover a slow body, so wait with a deadline of our own.
            return future.get(left, TimeUnit.NANOSECONDS);
        } finally {
            future.cancel(true);
        }
    }

    protected HttpRequest.Builder post(String url, Object body) {
        return HttpRequest.newBuilder(URI.create(url)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public Optional<String> complete(String system, String data, Map<String, Object> schema, Duration timeout) {
        if (System.currentTimeMillis() < pausedUntil) return Optional.empty();
        try {
            long deadline = System.nanoTime() + timeout.toNanos();
            var res = send(system, data, schema, deadline);
            // A busy provider often answers the next attempt. One retry, inside the same deadline.
            if (res.statusCode() >= 500) res = send(system, data, schema, deadline);
            if (res.statusCode() == 429) {
                pausedUntil = System.currentTimeMillis() + QUOTA_PAUSE.toMillis();
                log.warn("LLM quota reached; using fallbacks for {} seconds", QUOTA_PAUSE.toSeconds());
                return Optional.empty();
            }
            if (res.statusCode() != 200) {
                log.warn("LLM request failed with status {}", res.statusCode());
                return Optional.empty();
            }
            return Optional.ofNullable(text(json.readTree(res.body()))).map(String::strip).filter(s -> !s.isEmpty());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            log.warn("LLM call failed: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    static final class Gemini extends HttpLlmClient {
        private final String url, key;

        Gemini(JsonMapper json, String baseUrl, String model, String key) {
            super(json);
            this.url = baseUrl + "/v1beta/models/" + model + ":generateContent";
            this.key = key;
        }

        @Override
        protected HttpRequest.Builder request(String system, String data, Map<String, Object> schema) {
            Map<String, Object> config = schema == null ? Map.of()
                    : Map.of("responseMimeType", "application/json", "responseJsonSchema", schema);
            return post(url, Map.of(
                    "systemInstruction", Map.of("parts", List.of(Map.of("text", system))),
                    "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", data)))),
                    "generationConfig", config))
                    .header("x-goog-api-key", key);
        }

        @Override
        protected String text(JsonNode res) {
            return res.path("candidates").path(0).path("content").path("parts").path(0).path("text").asString("");
        }
    }

    static final class Groq extends HttpLlmClient {
        private final String url, model, key;

        Groq(JsonMapper json, String baseUrl, String model, String key) {
            super(json);
            this.url = baseUrl + "/openai/v1/chat/completions";
            this.model = model;
            this.key = key;
        }

        @Override
        protected HttpRequest.Builder request(String system, String data, Map<String, Object> schema) {
            var messages = List.of(Map.of("role", "system", "content", system), Map.of("role", "user", "content", data));
            Map<String, Object> body = schema == null
                    ? Map.of("model", model, "messages", messages)
                    : Map.of("model", model, "messages", messages, "response_format", Map.of("type", "json_schema",
                    "json_schema", Map.of("name", "reply", "strict", true, "schema", schema)));
            return post(url, body).header("Authorization", "Bearer " + key);
        }

        @Override
        protected String text(JsonNode res) {
            return res.path("choices").path(0).path("message").path("content").asString("");
        }
    }
}
