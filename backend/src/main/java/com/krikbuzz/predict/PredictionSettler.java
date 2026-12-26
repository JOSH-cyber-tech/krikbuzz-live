package com.krikbuzz.predict;

import com.krikbuzz.match.BallHook;
import com.krikbuzz.match.engine.Ball;
import com.krikbuzz.match.engine.MatchState;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Scores predictions in the same transaction as the ball that ends the over. */
@Component
public class PredictionSettler implements BallHook {
    public record OverResult(String type, int gameNo, int innings, int over, int runs, String bucket) {}

    private final JdbcClient db;

    PredictionSettler(JdbcClient db) {
        this.db = db;
    }

    @Override
    public List<Object> onBall(String matchId, Ball ball, MatchState.Effect effect) {
        var events = new ArrayList<>();
        if (effect.overEnded() || effect.inningsEnded()) {
            events.add(settle(matchId, ball.gameNo(), ball.innings(), ball.overNo()));
        }
        if (effect.inningsEnded()) {
            // Overs that never started are voided.
            db.sql("""
                    update predictions set status = 'void'
                    where match_id = ? and game_no = ? and innings = ? and over_no > ? and status = 'pending'""")
                    .params(matchId, ball.gameNo(), ball.innings(), ball.overNo()).update();
        }
        return events;
    }

    /** Safe to repeat: only pending rows are touched. */
    public OverResult settle(String matchId, int gameNo, int innings, int over) {
        int runs = db.sql("""
                select coalesce(sum(bat_runs + extra_runs), 0) from balls
                where match_id = ? and game_no = ? and innings = ? and over_no = ?""")
                .params(matchId, gameNo, innings, over).query(Integer.class).single();
        String actual = Buckets.of(runs);
        for (String picked : Buckets.ALL) {
            db.sql("""
                    update predictions set status = 'scored', points = ?
                    where match_id = ? and game_no = ? and innings = ? and over_no = ? and bucket = ? and status = 'pending'""")
                    .params(Buckets.points(picked, actual), matchId, gameNo, innings, over, picked).update();
        }
        return new OverResult("over_result", gameNo, innings, over, runs, actual);
    }
}
