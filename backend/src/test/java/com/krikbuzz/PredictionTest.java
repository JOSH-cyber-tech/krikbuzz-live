package com.krikbuzz;

import com.krikbuzz.match.MatchService;
import com.krikbuzz.predict.Buckets;
import com.krikbuzz.predict.PredictionSettler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class PredictionTest extends IntegrationTest {
    @Autowired
    MatchService matches;
    @Autowired
    PredictionSettler settler;

    private Reply predict(String match, int innings, int over, String bucket, String token) {
        return call("POST", "/api/matches/" + match + "/predictions",
                Map.of("innings", innings, "over", over, "bucket", bucket), token);
    }

    @Test
    void scoringRules() {
        assertThat(Buckets.of(5)).isEqualTo("0-5");
        assertThat(Buckets.of(6)).isEqualTo("6-10");
        assertThat(Buckets.of(10)).isEqualTo("6-10");
        assertThat(Buckets.of(11)).isEqualTo("11+");
        assertThat(Buckets.points("6-10", "6-10")).isEqualTo(10);
        assertThat(Buckets.points("0-5", "6-10")).isEqualTo(3);
        assertThat(Buckets.points("0-5", "11+")).isZero();
    }

    @Test
    void onlyTheNextOverIsOpenAndItLocksOnItsFirstDelivery() {
        String m = newMatch(), fan = newFan();
        assertThat(predict(m, 1, 2, "0-5", fan).status()).isEqualTo(409);
        assertThat(predict(m, 1, 1, "0-5", fan).status()).isEqualTo(200);
        assertThat(predict(m, 1, 1, "6-10", fan).status()).isEqualTo(409);
        matches.bowl(m);
        assertThat(predict(m, 1, 1, "0-5", newFan()).status()).isEqualTo(409);
        assertThat(predict(m, 1, 2, "0-5", fan).status()).isEqualTo(200);
        assertThat(predict(m, 1, 2, "7-9", newFan()).status()).isEqualTo(400);
        assertThat(predict(m, 1, 2, "0-5", null).status()).isEqualTo(401);
    }

    @Test
    void concurrentDuplicatesGetExactlyOneAcceptance() throws Exception {
        String m = newMatch(), fan = newFan();
        try (var pool = Executors.newFixedThreadPool(16)) {
            var tasks = IntStream.range(0, 16)
                    .<Callable<Integer>>mapToObj(i -> () -> predict(m, 1, 1, "0-5", fan).status()).toList();
            var codes = new java.util.ArrayList<Integer>();
            for (var f : pool.invokeAll(tasks)) codes.add(f.get());
            assertThat(codes).filteredOn(c -> c == 200).hasSize(1);
            assertThat(codes).filteredOn(c -> c == 409).hasSize(15);
        }
    }

    @Test
    void theOverIsScoredOnAllItsRunsOnceAndShowsOnTheLeaderboard() {
        String m = newMatch();
        String[] fans = {newFan(), newFan(), newFan()};
        for (int i = 0; i < 3; i++) predict(m, 1, 1, Buckets.ALL.get(i), fans[i]);
        while (!matches.scoreboard(m).score().overs().equals("1.0")) matches.bowl(m);
        int runs = db.sql("select sum(bat_runs + extra_runs) from balls where match_id = ?").param(m)
                .query(Integer.class).single();
        var board = call("GET", "/api/matches/" + m + "/leaderboard", null, null).body().get("leaderboard");
        assertThat(board.size()).isEqualTo(3);
        assertThat(board.get(0).get("points").asInt()).isEqualTo(10);
        assertThat(board.get(0).get("rank").asInt()).isEqualTo(1);
        var mine = call("GET", "/api/matches/" + m + "/predictions/me", null,
                fans[Buckets.ALL.indexOf(Buckets.of(runs))]).body().get("predictions").get(0);
        assertThat(mine.get("points").asInt()).isEqualTo(10);
        String before = board.toString();
        settler.settle(m, 1, 1, 1);
        assertThat(call("GET", "/api/matches/" + m + "/leaderboard", null, null).body().get("leaderboard").toString())
                .isEqualTo(before);
    }

    @Test
    void anOverThatNeverStartsIsVoided() {
        String m = newMatch(), fan = newFan();
        // Bowl until the innings ends, predicting every over that opens.
        while (true) {
            var open = matches.scoreboard(m).openOver();
            if (open != null && open.innings() == 2) break;
            if (open != null) predict(m, open.innings(), open.over(), "6-10", fan);
            matches.bowl(m);
        }
        assertThat(db.sql("select count(*) from predictions where match_id = ? and status = 'pending'").param(m)
                .query(Long.class).single()).isZero();
        int overs = db.sql("select max(over_no) from balls where match_id = ? and innings = 1").param(m)
                .query(Integer.class).single();
        assertThat(db.sql("select count(*) from predictions where match_id = ? and status = 'scored' and over_no > ?")
                .params(m, overs).query(Long.class).single()).isZero();
    }
}
