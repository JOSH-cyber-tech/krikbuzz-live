package com.krikbuzz;

import com.krikbuzz.match.MatchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ScorecardTest extends IntegrationTest {
    @Autowired
    MatchService matches;

    private static int sum(JsonNode list, String field) {
        int total = 0;
        for (var row : list) total += row.get(field).asInt();
        return total;
    }

    @Test
    void everyInningsAddsUpAndMatchesTheDatabase() {
        String m = newMatch();
        for (int i = 0; i < 180; i++) matches.bowl(m);
        var card = call("GET", "/api/matches/" + m + "/scorecard", null, null).body();
        assertThat(card.get("innings").size()).isGreaterThanOrEqualTo(1);
        for (var innings : card.get("innings")) {
            record Recount(int runs, int wickets, int runouts) {}
            var db1 = db.sql("""
                    select sum(bat_runs + extra_runs) as runs, count(wicket_type) as wickets,
                      count(*) filter (where wicket_type = 'runout') as runouts
                    from balls where match_id = ? and game_no = ? and innings = ?""")
                    .params(m, card.get("gameNo").asInt(), innings.get("innings").asInt()).query(Recount.class).single();
            assertThat(innings.get("runs").asInt()).isEqualTo(db1.runs());
            assertThat(innings.get("wickets").asInt()).isEqualTo(db1.wickets());
            assertThat(sum(innings.get("batting"), "runs") + innings.get("extras").get("total").asInt()).isEqualTo(db1.runs());
            assertThat(sum(innings.get("bowling"), "wickets")).isEqualTo(db1.wickets() - db1.runouts());
            assertThat(innings.get("fallOfWickets").size()).isEqualTo(db1.wickets());
        }
    }

    @Test
    void repeatedWrongPasswordsAreThrottled() {
        String email = "lock-" + java.util.UUID.randomUUID() + "@test.local";
        call("POST", "/api/auth/signup", Map.of("email", email, "password", "secret123", "name", "Lock"), null);
        for (int i = 0; i < 10; i++) {
            assertThat(call("POST", "/api/auth/login", Map.of("email", email, "password", "wrong-one"), null).status())
                    .isEqualTo(401);
        }
        assertThat(call("POST", "/api/auth/login", Map.of("email", email, "password", "secret123"), null).status())
                .isEqualTo(429);
    }
}
