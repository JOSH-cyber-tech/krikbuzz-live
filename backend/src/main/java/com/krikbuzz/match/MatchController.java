package com.krikbuzz.match;

import com.krikbuzz.common.ApiException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/matches")
public class MatchController {
    record Simulate(Integer balls) {}

    private final MatchService matches;
    private final BallRepo balls;

    MatchController(MatchService matches, BallRepo balls) {
        this.matches = matches;
        this.balls = balls;
    }

    @GetMapping
    Map<String, Object> list() {
        List<Map<String, Object>> out = matches.matches().stream()
                // Test fixtures are never listed.
                .filter(m -> !m.id().startsWith("t-"))
                .map(m -> {
                    var s = matches.scoreboard(m.id());
                    return Map.<String, Object>of("id", m.id(), "teamA", m.teamA(), "teamB", m.teamB(),
                            "status", m.status(), "gameNo", s.gameNo(), "battingTeam", s.battingTeam(), "score", s.score());
                }).toList();
        return Map.of("matches", out);
    }

    @GetMapping("/{id}")
    Messages.Scoreboard snapshot(@PathVariable String id) {
        return matches.scoreboard(id);
    }

    @GetMapping("/{id}/balls")
    Map<String, Object> balls(@PathVariable String id, @RequestParam(defaultValue = "0") long since) {
        matches.require(id);
        if (since < 0) throw ApiException.badRequest("since must be 0 or more");
        return Map.of("balls", balls.after(id, since, Integer.MAX_VALUE));
    }

    @PostMapping("/{id}/simulate")
    Map<String, Object> simulate(@PathVariable String id, @RequestBody(required = false) Simulate body) {
        var match = matches.require(id);
        int n = body == null || body.balls() == null ? 1 : body.balls();
        if (n < 1 || n > 120) throw ApiException.badRequest("balls must be 1 to 120");
        long last = match.lastSeq();
        for (int i = 0; i < n; i++) last = matches.bowl(id);
        return Map.of("balls", n, "lastSeq", last);
    }
}
