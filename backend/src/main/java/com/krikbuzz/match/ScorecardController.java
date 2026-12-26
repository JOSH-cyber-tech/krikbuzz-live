package com.krikbuzz.match;

import com.krikbuzz.match.engine.Ball;
import com.krikbuzz.match.engine.MatchState;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The full card of the current game, rebuilt from the stored balls by the same rules as the live score. */
@RestController
public class ScorecardController {
    public record Batting(String name, int runs, int balls, int fours, int sixes, String howOut) {}

    public record Bowling(String name, String overs, int runs, int wickets) {}

    public record Extras(int wides, int noballs, int byes, int legbyes, int total) {}

    public record FallOfWicket(int wicket, int runs, String over, String player) {}

    public record Innings(int innings, String team, int runs, int wickets, String overs, List<Batting> batting,
                          List<Bowling> bowling, Extras extras, List<FallOfWicket> fallOfWickets) {}

    public record Scorecard(String matchId, int gameNo, List<Innings> innings) {}

    private final MatchService matches;
    private final BallRepo balls;

    ScorecardController(MatchService matches, BallRepo balls) {
        this.matches = matches;
        this.balls = balls;
    }

    @GetMapping("/api/matches/{id}/scorecard")
    Scorecard scorecard(@PathVariable String id) {
        var match = matches.require(id);
        var all = balls.raw(id, match.gameNo(), 0).stream().filter(b -> b.gameNo() == match.gameNo()).toList();
        var state = new MatchState(match.teamA(), match.teamB(), match.gameNo());
        var out = new ArrayList<Innings>();
        for (int number = 1; number <= 2; number++) {
            int n = number;
            var mine = all.stream().filter(b -> b.innings() == n).toList();
            if (mine.isEmpty()) continue;
            var dismissals = new LinkedHashMap<String, String>();
            var fall = new ArrayList<FallOfWicket>();
            int wides = 0, noballs = 0, byes = 0, legbyes = 0;
            for (Ball b : mine) {
                state.apply(b);
                if (b.wicketType() != null) {
                    dismissals.put(b.playerOut(), howOut(b));
                    fall.add(new FallOfWicket(state.wickets(), state.runs(), MatchState.overs(state.legalBalls()),
                            b.playerOut()));
                }
                if (Ball.WIDE.equals(b.extraType())) wides += b.extraRuns();
                if (Ball.NO_BALL.equals(b.extraType())) noballs += b.extraRuns();
                if (Ball.BYE.equals(b.extraType())) byes += b.extraRuns();
                if (Ball.LEG_BYE.equals(b.extraType())) legbyes += b.extraRuns();
            }
            var batting = state.batters().stream()
                    .map(p -> new Batting(p.name, p.runs, p.balls, p.fours, p.sixes,
                            dismissals.getOrDefault(p.name, "not out")))
                    .toList();
            var bowling = state.bowlers().stream()
                    .map(p -> new Bowling(p.name, MatchState.overs(p.legalBalls), p.runs, p.wickets))
                    .toList();
            out.add(new Innings(n, state.battingTeam(), state.runs(), state.wickets(),
                    MatchState.overs(state.legalBalls()), batting, bowling,
                    new Extras(wides, noballs, byes, legbyes, wides + noballs + byes + legbyes), fall));
        }
        return new Scorecard(id, match.gameNo(), out);
    }

    private static String howOut(Ball b) {
        return switch (b.wicketType()) {
            case Ball.RUN_OUT -> "run out";
            case "bowled" -> "b " + b.bowler();
            case "caught" -> "caught, b " + b.bowler();
            default -> b.wicketType() + " b " + b.bowler();
        };
    }
}
