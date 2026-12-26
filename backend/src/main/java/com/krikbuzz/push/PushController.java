package com.krikbuzz.push;

import com.krikbuzz.common.ApiException;
import com.krikbuzz.match.MatchService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class PushController {
    record Subscription(String endpoint) {}

    private final PushService push;
    private final MatchService matches;
    private final JdbcClient db;

    PushController(PushService push, MatchService matches, JdbcClient db) {
        this.push = push;
        this.matches = matches;
        this.db = db;
    }

    /** publicKey is empty when alerts are not configured on this server. */
    @GetMapping("/api/push/key")
    Map<String, String> key() {
        return Map.of("publicKey", push.enabled() ? push.publicKey() : "");
    }

    @PostMapping("/api/matches/{id}/push")
    Map<String, Boolean> subscribe(@PathVariable String id, @RequestBody Subscription body,
                                   @AuthenticationPrincipal Jwt user) {
        matches.require(id);
        if (!push.enabled()) throw ApiException.notFound("Wicket alerts are not set up on this server");
        if (body.endpoint() == null || body.endpoint().length() > 1000 || !PushService.allowed(body.endpoint())) {
            throw ApiException.badRequest("Not a supported push service");
        }
        db.sql("""
                insert into push_subscriptions (endpoint, match_id, user_id) values (?,?,?)
                on conflict (endpoint) do update set match_id = excluded.match_id, user_id = excluded.user_id""")
                .params(body.endpoint(), id, user.getSubject()).update();
        return Map.of("subscribed", true);
    }

    @DeleteMapping("/api/matches/{id}/push")
    Map<String, Boolean> unsubscribe(@PathVariable String id, @RequestBody Subscription body,
                                     @AuthenticationPrincipal Jwt user) {
        matches.require(id);
        db.sql("delete from push_subscriptions where endpoint = ? and user_id = ?")
                .params(body.endpoint(), user.getSubject()).update();
        return Map.of("subscribed", false);
    }
}
