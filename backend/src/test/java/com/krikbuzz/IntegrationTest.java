package com.krikbuzz;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;

/** Runs against a real server on a random port. Needs scripts/dev-services.sh. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class IntegrationTest {
    @LocalServerPort
    protected int port;
    @Autowired
    protected JdbcClient db;
    @Autowired
    protected JsonMapper json;

    protected final HttpClient http = HttpClient.newHttpClient();

    public record Reply(int status, JsonNode body) {}

    protected Reply call(String method, String path, Object body, String token) {
        try {
            var req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .header("Content-Type", "application/json");
            if (token != null) req.header("Authorization", "Bearer " + token);
            req.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            var res = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
            return new Reply(res.statusCode(), res.body().isEmpty() ? null : json.readTree(res.body()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    protected String newFan() {
        var r = call("POST", "/api/auth/signup", Map.of("email", "fan-" + UUID.randomUUID() + "@test.local",
                "password", "secret123", "name", "Fan"), null);
        return r.body().get("token").asString();
    }

    protected String adminToken() {
        return call("POST", "/api/auth/login",
                Map.of("email", "admin@test.local", "password", "admin-test-password"), null).body().get("token").asString();
    }

    /** A private match, so tests do not interfere with each other. */
    protected String newMatch() {
        String id = "t-" + UUID.randomUUID().toString().substring(0, 8);
        db.sql("insert into matches (id, team_a, team_b, status) values (?, 'Coastal Chargers', 'Highland Hawks', 'live')")
                .param(id).update();
        return id;
    }
}
