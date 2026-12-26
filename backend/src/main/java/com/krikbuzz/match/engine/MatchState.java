package com.krikbuzz.match.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * All scoring rules, with no I/O. State is only ever changed by {@link #apply}, so a live tick,
 * a restart and a follower catching up all arrive at the same scoreboard.
 */
public final class MatchState {
    public static final int OVERS = 20, MAX_WICKETS = 10, MAX_BOWLER_OVERS = 4, LAST_BALLS = 6;

    public static final class Batter {
        public final String name;
        public int runs, balls, fours, sixes;
        public boolean out;

        Batter(String name) { this.name = name; }
    }

    public static final class Bowler {
        public final String name;
        public int oversBowled, legalBalls, runs, wickets;

        Bowler(String name) { this.name = name; }
    }

    /** A ball with the score just after it. */
    public record Scored(Ball ball, int runs, int wickets, int legalBalls) {}

    public record OverRef(int gameNo, int innings, int over) {}

    /** What the given delivery will finish, worked out before it is applied. */
    public record Effect(boolean overEnded, boolean inningsEnded) {}

    public final String teamA, teamB;

    private int gameNo;
    private int innings;
    private long lastSeq;
    private int runs, wickets, legalBalls;
    private Integer target;
    private String striker, nonStriker, bowler, previousBowler;
    private int ballsInCurrentOver;
    private boolean freeHit;
    private final Map<String, Batter> batters = new LinkedHashMap<>();
    private final Map<String, Bowler> bowlers = new LinkedHashMap<>();
    private final Deque<Scored> lastBalls = new ArrayDeque<>();

    public MatchState(String teamA, String teamB, int gameNo) {
        this.teamA = teamA;
        this.teamB = teamB;
        openInnings(gameNo, 1, null);
    }

    private void openInnings(int game, int inn, Integer newTarget) {
        gameNo = game;
        innings = inn;
        target = newTarget;
        runs = wickets = legalBalls = ballsInCurrentOver = 0;
        freeHit = false;
        bowler = previousBowler = null;
        batters.clear();
        bowlers.clear();
        var order = Squads.of(battingTeam());
        striker = order.get(0);
        nonStriker = order.get(1);
        batter(striker);
        batter(nonStriker);
    }

    public void apply(Ball b) {
        if (inningsComplete()) {
            if (innings == 1) openInnings(gameNo, 2, runs + 1);
            else openInnings(gameNo + 1, 1, null);
        }
        if (b.gameNo() != gameNo || b.innings() != innings) {
            throw new IllegalStateException("Ball " + b.seq() + " belongs to game " + b.gameNo() + " innings "
                    + b.innings() + ", expected game " + gameNo + " innings " + innings);
        }
        validate(b);
        lastSeq = b.seq();
        striker = b.striker();
        nonStriker = b.nonStriker();
        bowler = b.bowler();
        Batter onStrike = batter(striker);
        batter(nonStriker);
        Bowler bowling = bowlers.computeIfAbsent(bowler, Bowler::new);
        if (ballsInCurrentOver == 0) bowling.oversBowled++;
        ballsInCurrentOver++;

        runs += b.totalRuns();
        if (!Ball.WIDE.equals(b.extraType())) onStrike.balls++;
        onStrike.runs += b.batRuns();
        if (b.batRuns() == 4) onStrike.fours++;
        if (b.batRuns() == 6) onStrike.sixes++;
        boolean chargedToBowler = !Ball.BYE.equals(b.extraType()) && !Ball.LEG_BYE.equals(b.extraType());
        if (chargedToBowler) bowling.runs += b.totalRuns();
        if (b.legal()) {
            legalBalls++;
            bowling.legalBalls++;
        }
        if (Ball.NO_BALL.equals(b.extraType())) freeHit = true;
        else if (b.legal()) freeHit = false;

        if (runsRun(b) % 2 == 1) swapEnds();

        if (b.wicketType() != null) {
            wickets++;
            if (!Ball.RUN_OUT.equals(b.wicketType())) bowling.wickets++;
            batter(b.playerOut()).out = true;
            var order = Squads.of(battingTeam());
            String incoming = wickets < MAX_WICKETS ? order.get(wickets + 1) : null;
            if (b.playerOut().equals(striker)) striker = incoming;
            else nonStriker = incoming;
            if (incoming != null) batter(incoming);
        }

        if (b.legal() && legalBalls % 6 == 0) {
            swapEnds();
            previousBowler = bowler;
            bowler = null;
            ballsInCurrentOver = 0;
        }

        lastBalls.addFirst(new Scored(b, runs, wickets, legalBalls));
        while (lastBalls.size() > LAST_BALLS) lastBalls.removeLast();
    }

    private void validate(Ball b) {
        if (b.wicketType() == null) return;
        boolean runOutOnly = freeHit || !b.legal();
        if (runOutOnly && !Ball.RUN_OUT.equals(b.wicketType())) {
            throw new IllegalArgumentException("Only a run out is possible on this delivery");
        }
        if (!b.playerOut().equals(b.striker()) && !b.playerOut().equals(b.nonStriker())) {
            throw new IllegalArgumentException("The player out is not at the crease");
        }
    }

    /** Runs the batters physically ran, which decides who faces next. */
    private static int runsRun(Ball b) {
        if (b.extraType() == null) return b.batRuns();
        return switch (b.extraType()) {
            case Ball.WIDE -> b.extraRuns() - 1;
            case Ball.NO_BALL -> b.batRuns();
            default -> b.extraRuns();
        };
    }

    private void swapEnds() {
        String t = striker;
        striker = nonStriker;
        nonStriker = t;
    }

    private Batter batter(String name) {
        return batters.computeIfAbsent(name, Batter::new);
    }

    public Effect effectOf(Ball b) {
        MatchState s = upcoming();
        int legal = s.legalBalls + (b.legal() ? 1 : 0);
        boolean innings = s.wickets + (b.wicketType() != null ? 1 : 0) >= MAX_WICKETS || legal >= OVERS * 6
                || (s.target != null && s.runs + b.totalRuns() >= s.target);
        return new Effect(b.legal() && legal % 6 == 0, innings);
    }

    public boolean inningsComplete() {
        return wickets >= MAX_WICKETS || legalBalls >= OVERS * 6 || (target != null && runs >= target);
    }

    /** The state the next delivery will be bowled in: a finished innings is already turned over. */
    public MatchState upcoming() {
        if (!inningsComplete()) return this;
        var next = new MatchState(teamA, teamB, gameNo);
        if (innings == 1) next.openInnings(gameNo, 2, runs + 1);
        else next.openInnings(gameNo + 1, 1, null);
        next.lastSeq = lastSeq;
        return next;
    }

    /** The next over with no delivery yet, or null while the last over of an innings is being bowled. */
    public OverRef openOver() {
        MatchState s = upcoming();
        int over = s.legalBalls / 6 + (s.ballsInCurrentOver > 0 ? 2 : 1);
        return over > OVERS ? null : new OverRef(s.gameNo, s.innings, over);
    }

    public List<String> eligibleBowlers() {
        var out = new ArrayList<String>();
        for (String name : Squads.bowlers(bowlingTeam())) {
            Bowler b = bowlers.get(name);
            if (!name.equals(previousBowler) && (b == null || b.oversBowled < MAX_BOWLER_OVERS)) out.add(name);
        }
        return out;
    }

    public static String overs(int legalBalls) {
        return legalBalls / 6 + "." + legalBalls % 6;
    }

    public static double runRate(int runs, int legalBalls) {
        return legalBalls == 0 ? 0 : Math.round(runs * 600.0 / legalBalls) / 100.0;
    }

    public String battingTeam() { return innings == 1 ? teamA : teamB; }
    public String bowlingTeam() { return innings == 1 ? teamB : teamA; }
    public int gameNo() { return gameNo; }
    public int innings() { return innings; }
    public long lastSeq() { return lastSeq; }
    public int runs() { return runs; }
    public int wickets() { return wickets; }
    public int legalBalls() { return legalBalls; }
    public Integer target() { return target; }
    public String striker() { return striker; }
    public String nonStriker() { return nonStriker; }
    /** Null between overs. */
    public String bowler() { return bowler; }
    public String previousBowler() { return previousBowler; }
    public int ballsInCurrentOver() { return ballsInCurrentOver; }
    public boolean freeHit() { return freeHit; }
    public Batter batterStats(String name) { return name == null ? null : batters.get(name); }
    public Bowler bowlerStats(String name) { return name == null ? null : bowlers.get(name); }
    /** In order of arrival at the crease, and of first over bowled. */
    public List<Batter> batters() { return List.copyOf(batters.values()); }
    public List<Bowler> bowlers() { return List.copyOf(bowlers.values()); }
    public List<Scored> lastBalls() { return List.copyOf(lastBalls); }
}
