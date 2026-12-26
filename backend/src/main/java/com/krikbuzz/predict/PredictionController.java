package com.krikbuzz.predict;

import com.krikbuzz.common.ApiException;
import com.krikbuzz.match.MatchService;
import com.krikbuzz.match.engine.MatchState;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/matches/{id}")
public class PredictionController {
    record Submit(Integer innings, Integer over, String bucket) {}

    public record Prediction(int gameNo, int innings, int over, String bucket, int points, String status) {}

    public record Standing(int rank, String userId, String name, long points) {}

    private final MatchService matches;
    private final JdbcClient db;

    PredictionController(MatchService matches, JdbcClient db) {
        this.matches = matches;
        this.db = db;
    }

    @PostMapping("/predictions")
    Map<String, Prediction> submit(@PathVariable String id, @RequestBody Submit body, @AuthenticationPrincipal Jwt user) {
        matches.require(id);
        if (body.innings() == null || body.over() == null || body.bucket() == null || body.innings() < 1
                || body.innings() > 2 || body.over() < 1 || body.over() > MatchState.OVERS
                || !Buckets.ALL.contains(body.bucket())) {
            throw ApiException.badRequest("Send innings (1-2), over (1-20) and bucket (0-5, 6-10 or 11+)");
        }
        // Under the match lock, so no delivery can slip in between the check and the insert.
        return matches.exclusive(id, state -> {
            var open = state.openOver();
            if (open == null || open.innings() != body.innings() || open.over() != body.over()) {
                throw ApiException.conflict("That over is not open for predictions");
            }
            try {
                db.sql("""
                        insert into predictions (match_id, game_no, innings, over_no, user_id, bucket)
                        values (?,?,?,?,?,?)""")
                        .params(id, open.gameNo(), open.innings(), open.over(), user.getSubject(), body.bucket()).update();
            } catch (DuplicateKeyException e) {
                throw ApiException.conflict("You have already predicted this over");
            }
            return Map.of("prediction",
                    new Prediction(open.gameNo(), open.innings(), open.over(), body.bucket(), 0, "pending"));
        });
    }

    @GetMapping("/predictions/me")
    Map<String, List<Prediction>> mine(@PathVariable String id, @AuthenticationPrincipal Jwt user) {
        matches.require(id);
        return Map.of("predictions", db.sql("""
                        select game_no, innings, over_no, bucket, points, status from predictions
                        where match_id = ? and user_id = ? order by game_no desc, innings desc, over_no desc limit 10""")
                .params(id, user.getSubject())
                .query((rs, i) -> new Prediction(rs.getInt("game_no"), rs.getInt("innings"), rs.getInt("over_no"),
                        rs.getString("bucket"), rs.getInt("points"), rs.getString("status")))
                .list());
    }

    @GetMapping("/leaderboard")
    Map<String, List<Standing>> leaderboard(@PathVariable String id) {
        matches.require(id);
        return Map.of("leaderboard", db.sql("""
                        select rank() over (order by sum(p.points) desc) as rank, u.id as user_id, u.name,
                               sum(p.points) as points
                        from predictions p join users u on u.id = p.user_id
                        where p.match_id = ? and p.status = 'scored'
                        group by u.id, u.name order by points desc, u.name, u.id limit 100""")
                .param(id)
                .query((rs, i) -> new Standing(rs.getInt("rank"), rs.getString("user_id"), rs.getString("name"),
                        rs.getLong("points")))
                .list());
    }
}
