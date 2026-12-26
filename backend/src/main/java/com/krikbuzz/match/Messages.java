package com.krikbuzz.match;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.krikbuzz.match.engine.Ball;
import com.krikbuzz.match.engine.MatchState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** JSON shapes. Only {@link BallMessage} carries a "seq" field. */
public final class Messages {
    private Messages() {}

    public record Score(int runs, int wickets, String overs, double runRate) {
        static Score of(int runs, int wickets, int legalBalls) {
            return new Score(runs, wickets, MatchState.overs(legalBalls), MatchState.runRate(runs, legalBalls));
        }
    }

    public record Wicket(String type, String playerOut) {}

    public record BallMessage(String type, long seq, String matchId, int gameNo, int innings, int over, int ballInOver,
                              String striker, String nonStriker, String bowler, int batRuns, int extraRuns,
                              String extraType, Wicket wicket, Score score, long ts,
                              @JsonInclude(JsonInclude.Include.NON_NULL) String commentary) {
        public static BallMessage of(String matchId, Ball b, int runs, int wickets, int legalBalls, String commentary) {
            return new BallMessage("ball", b.seq(), matchId, b.gameNo(), b.innings(), b.overNo(), b.ballInOver(),
                    b.striker(), b.nonStriker(), b.bowler(), b.batRuns(), b.extraRuns(), b.extraType(),
                    b.wicketType() == null ? null : new Wicket(b.wicketType(), b.playerOut()),
                    Score.of(runs, wickets, legalBalls), b.createdAtMillis(), commentary);
        }
    }

    public record BatterLine(String name, int runs, int balls, int fours, int sixes, boolean onStrike) {}

    public record BowlerLine(String name, String overs, int runs, int wickets) {}

    public record Scoreboard(String type, String matchId, String teamA, String teamB, String status, int gameNo,
                             int innings, String battingTeam, String bowlingTeam, Score score, Integer target,
                             Integer runsNeeded, Integer ballsRemaining, Double requiredRunRate,
                             List<BatterLine> batters, BowlerLine bowler, boolean freeHit,
                             List<BallMessage> lastBalls, MatchState.OverRef openOver, long lastSeq) {
        static Scoreboard of(String matchId, String status, MatchState s) {
            Integer needed = null, remaining = null;
            Double required = null;
            if (s.target() != null) {
                needed = Math.max(0, s.target() - s.runs());
                remaining = MatchState.OVERS * 6 - s.legalBalls();
                required = remaining == 0 ? 0 : Math.round(needed * 600.0 / remaining) / 100.0;
            }
            var batters = new ArrayList<BatterLine>();
            for (String name : new String[]{s.striker(), s.nonStriker()}) {
                var b = s.batterStats(name);
                if (b != null) batters.add(new BatterLine(name, b.runs, b.balls, b.fours, b.sixes, name.equals(s.striker())));
            }
            var recent = s.lastBalls();
            String bowlerName = s.bowler() != null || recent.isEmpty() ? s.bowler() : recent.getFirst().ball().bowler();
            var bw = s.bowlerStats(bowlerName);
            var last = new ArrayList<BallMessage>();
            for (var x : recent) last.add(BallMessage.of(matchId, x.ball(), x.runs(), x.wickets(), x.legalBalls(), null));
            Collections.reverse(last);
            return new Scoreboard("scoreboard", matchId, s.teamA, s.teamB, status, s.gameNo(), s.innings(),
                    s.battingTeam(), s.bowlingTeam(), Score.of(s.runs(), s.wickets(), s.legalBalls()), s.target(), needed,
                    remaining, required, batters,
                    bw == null ? null : new BowlerLine(bw.name, MatchState.overs(bw.legalBalls), bw.runs, bw.wickets),
                    s.freeHit(), last, s.openOver(), s.lastSeq());
        }
    }
}
