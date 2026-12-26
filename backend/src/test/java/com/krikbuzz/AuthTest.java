package com.krikbuzz;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AuthTest extends IntegrationTest {
    @Test
    void healthIsPublic() {
        var r = call("GET", "/api/health", null, null);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.body().get("status").asString()).isEqualTo("ok");
    }

    @Test
    void signupAlwaysMakesAFanAndLowerCasesEmail() {
        String email = "Mixed." + UUID.randomUUID() + "@Test.Local";
        var r = call("POST", "/api/auth/signup",
                Map.of("email", email, "password", "secret123", "name", "Asha", "role", "admin"), null);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.body().get("user").get("role").asString()).isEqualTo("fan");
        assertThat(r.body().get("user").get("email").asString()).isEqualTo(email.toLowerCase());
        var again = call("POST", "/api/auth/signup",
                Map.of("email", email.toUpperCase(), "password", "secret123", "name", "Asha"), null);
        assertThat(again.status()).isEqualTo(409);
        assertThat(again.body().has("error")).isTrue();
        var login = call("POST", "/api/auth/login", Map.of("email", email, "password", "secret123"), null);
        assertThat(login.status()).isEqualTo(200);
    }

    @Test
    void errorsUseTheSameShape() {
        assertThat(call("POST", "/api/auth/signup", Map.of("email", "nope", "password", "1", "name", ""), null).status())
                .isEqualTo(400);
        var bad = call("POST", "/api/auth/login", Map.of("email", "x@y.zz", "password", "wrong-password"), null);
        assertThat(bad.status()).isEqualTo(401);
        assertThat(bad.body().has("error")).isTrue();
        var noToken = call("POST", "/api/matches/demo/chat", Map.of("text", "hi"), null);
        assertThat(noToken.status()).isEqualTo(401);
        assertThat(noToken.body().has("error")).isTrue();
        assertThat(call("POST", "/api/matches/demo/chat", Map.of("text", "hi"), "garbage").status()).isEqualTo(401);
    }

    @Test
    void fanCannotSimulate() {
        var r = call("POST", "/api/matches/demo/simulate", Map.of(), newFan());
        assertThat(r.status()).isEqualTo(403);
        assertThat(r.body().has("error")).isTrue();
    }
}
