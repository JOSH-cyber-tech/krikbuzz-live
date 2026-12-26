package com.krikbuzz;

import com.krikbuzz.match.MatchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EngineIntegrationTest extends IntegrationTest {
    @Autowired
    MatchService matches;

    private record Recount(int runs, int wickets, int legal) {}

    private Recount recount(String match) {
        return db.sql("""
                        select coalesce(sum(bat_runs + extra_runs), 0) as runs, count(wicket_type) as wickets,
                          count(*) filter (where extra_type is null or extra_type not in ('wide','noball')) as legal
                        from balls where match_id = :m and (game_no, innings) =
                          (select game_no, innings from balls where match_id = :m order by seq desc limit 1)""")
                .param("m", match).query(Recount.class).single();
    }

    @Test
    void after2000BallsTheScoreboardEqualsARecountEvenAfterARestart() {
        String m = newMatch();
        for (int i = 0; i < 2000; i++) matches.bowl(m);
        var live = matches.scoreboard(m);
        var db = recount(m);
        assertThat(live.lastSeq()).isEqualTo(2000);
        assertThat(live.score().runs()).isEqualTo(db.runs());
        assertThat(live.score().wickets()).isEqualTo(db.wickets());
        assertThat(live.score().overs()).isEqualTo(db.legal() / 6 + "." + db.legal() % 6);
        assertThat(live.gameNo()).isGreaterThan(1);

        matches.forget(m);
        assertThat(matches.scoreboard(m)).isEqualTo(live);
    }

    @Test
    void ballsApiReturnsEveryBallAfterSinceAscendingWithItsScore() {
        String m = newMatch();
        var r = call("POST", "/api/matches/" + m + "/simulate", Map.of("balls", 120), adminToken());
        assertThat(r.status()).isEqualTo(200);
        call("POST", "/api/matches/" + m + "/simulate", Map.of("balls", 120), adminToken());
        var balls = call("GET", "/api/matches/" + m + "/balls?since=100", null, null).body().get("balls");
        assertThat(balls.size()).isEqualTo(140);
        for (int i = 0; i < balls.size(); i++) assertThat(balls.get(i).get("seq").asLong()).isEqualTo(101 + i);
        var last = balls.get(balls.size() - 1);
        assertThat(last.get("score").get("runs").asInt()).isEqualTo(recount(m).runs());
        assertThat(last.get("type").asString()).isEqualTo("ball");
        assertThat(last.has("wicket")).isTrue();
        assertThat(last.has("extraType")).isTrue();
    }

    @Test
    void unknownMatchAndBadInput() {
        assertThat(call("GET", "/api/matches/nope/balls", null, null).status()).isEqualTo(404);
        assertThat(call("GET", "/api/matches/demo/balls?since=abc", null, null).status()).isEqualTo(400);
        assertThat(call("POST", "/api/matches/demo/simulate", Map.of("balls", 121), adminToken()).status()).isEqualTo(400);
        assertThat(call("POST", "/api/matches/nope/simulate", Map.of(), adminToken()).status()).isEqualTo(404);
    }
}
