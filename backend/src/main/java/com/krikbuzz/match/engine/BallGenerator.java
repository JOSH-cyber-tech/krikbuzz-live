package com.krikbuzz.match.engine;

import java.util.Random;

/** Picks the next delivery by weighted chance. Seed the Random to replay the same match. */
public final class BallGenerator {
    enum Outcome {
        DOT(330), ONE(300), TWO(80), THREE(10), FOUR(110), SIX(50), WICKET(48), WIDE(35), NO_BALL(10), BYE(10), LEG_BYE(17);

        final int weight;

        Outcome(int weight) { this.weight = weight; }
    }

    private static final String[] DISMISSALS = {"caught", "caught", "caught", "bowled", "bowled", "lbw", "stumped", Ball.RUN_OUT};

    private final Random random;

    public BallGenerator(Random random) {
        this.random = random;
    }

    public Ball next(MatchState current, long seq, long nowMillis) {
        MatchState s = current.upcoming();
        String bowler = s.bowler();
        if (bowler == null) {
            var eligible = s.eligibleBowlers();
            bowler = eligible.get(random.nextInt(eligible.size()));
        }
        int batRuns = 0, extraRuns = 0;
        String extraType = null, wicket = null, out = null;
        switch (pick()) {
            case DOT -> { }
            case ONE -> batRuns = 1;
            case TWO -> batRuns = 2;
            case THREE -> batRuns = 3;
            case FOUR -> batRuns = 4;
            case SIX -> batRuns = 6;
            case WICKET -> {
                wicket = s.freeHit() ? Ball.RUN_OUT : DISMISSALS[random.nextInt(DISMISSALS.length)];
                out = Ball.RUN_OUT.equals(wicket) && random.nextBoolean() ? s.nonStriker() : s.striker();
                if (Ball.RUN_OUT.equals(wicket)) batRuns = random.nextInt(2);
            }
            case WIDE -> {
                extraType = Ball.WIDE;
                extraRuns = random.nextInt(10) == 0 ? 2 : 1;
            }
            case NO_BALL -> {
                extraType = Ball.NO_BALL;
                extraRuns = 1;
                batRuns = new int[]{0, 0, 1, 1, 2, 4, 6}[random.nextInt(7)];
            }
            case BYE -> {
                extraType = Ball.BYE;
                extraRuns = random.nextInt(8) == 0 ? 4 : 1;
            }
            case LEG_BYE -> {
                extraType = Ball.LEG_BYE;
                extraRuns = random.nextInt(8) == 0 ? 4 : 1;
            }
        }
        return new Ball(seq, s.gameNo(), s.innings(), s.legalBalls() / 6 + 1, s.legalBalls() % 6 + 1,
                s.striker(), s.nonStriker(), bowler, batRuns, extraRuns, extraType, wicket, out, nowMillis);
    }

    private Outcome pick() {
        int total = 0;
        for (Outcome o : Outcome.values()) total += o.weight;
        int roll = random.nextInt(total);
        for (Outcome o : Outcome.values()) {
            roll -= o.weight;
            if (roll < 0) return o;
        }
        return Outcome.DOT;
    }
}
