package com.krikbuzz.match;

import com.krikbuzz.match.engine.Ball;
import com.krikbuzz.match.engine.BallGenerator;
import com.krikbuzz.match.engine.MatchState;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScoringRulesTest {
    private final MatchState s = new MatchState("Coastal Chargers", "Highland Hawks", 1);
    private long seq;

    private void bowl(int bat, int extra, String type) {
        play(bat, extra, type, null, null);
    }

    private void play(int bat, int extra, String type, String wicket, String out) {
        MatchState u = s.upcoming();
        String bowler = u.bowler() != null ? u.bowler() : u.eligibleBowlers().getFirst();
        s.apply(new Ball(++seq, u.gameNo(), u.innings(), u.legalBalls() / 6 + 1, u.legalBalls() % 6 + 1,
                u.striker(), u.nonStriker(), bowler, bat, extra, type, wicket, out, 0));
    }

    private void wicket() {
        play(0, 0, null, "bowled", s.upcoming().striker());
    }

    @Test
    void wideAddsARunIsNotLegalAndDoesNotCountForTheBatter() {
        String striker = s.striker();
        bowl(0, 1, Ball.WIDE);
        assertThat(s.runs()).isEqualTo(1);
        assertThat(s.legalBalls()).isZero();
        assertThat(s.batterStats(striker).balls).isZero();
        assertThat(s.striker()).isEqualTo(striker);
        assertThat(s.bowlerStats(s.bowler()).runs).isEqualTo(1);
    }

    @Test
    void noBallGivesAFreeHitThatLastsThroughAWideAndAllowsOnlyRunOut() {
        bowl(2, 1, Ball.NO_BALL);
        assertThat(s.runs()).isEqualTo(3);
        assertThat(s.legalBalls()).isZero();
        assertThat(s.freeHit()).isTrue();
        bowl(0, 1, Ball.WIDE);
        assertThat(s.freeHit()).isTrue();
        assertThatThrownBy(this::wicket).isInstanceOf(IllegalArgumentException.class);
        play(0, 0, null, Ball.RUN_OUT, s.striker());
        assertThat(s.wickets()).isEqualTo(1);
        assertThat(s.freeHit()).isFalse();
    }

    @Test
    void byesAndLegByesCountForNeitherBatterNorBowler() {
        String striker = s.striker();
        bowl(0, 1, Ball.BYE);
        bowl(0, 4, Ball.LEG_BYE);
        assertThat(s.runs()).isEqualTo(5);
        assertThat(s.legalBalls()).isEqualTo(2);
        assertThat(s.batterStats(striker).runs).isZero();
        assertThat(s.batterStats(striker).balls).isEqualTo(1);
        assertThat(s.bowlerStats(s.bowler()).runs).isZero();
    }

    @Test
    void runOutIsNotCreditedToTheBowlerAndTheNewBatterTakesThatEnd() {
        String striker = s.striker(), partner = s.nonStriker();
        play(1, 0, null, Ball.RUN_OUT, partner);
        assertThat(s.runs()).isEqualTo(1);
        assertThat(s.bowlerStats(s.bowler()).wickets).isZero();
        // They crossed for one, so the dismissed partner was at the striker's end.
        assertThat(s.nonStriker()).isEqualTo(striker);
        assertThat(s.striker()).isNotIn(striker, partner);
    }

    @Test
    void strikeRotatesOnOddRunsAndAtTheEndOfAnOver() {
        String a = s.striker(), b = s.nonStriker();
        bowl(1, 0, null);
        assertThat(s.striker()).isEqualTo(b);
        bowl(2, 0, null);
        assertThat(s.striker()).isEqualTo(b);
        bowl(0, 2, Ball.WIDE); // one run actually run
        assertThat(s.striker()).isEqualTo(a);
        for (int i = 0; i < 4; i++) bowl(0, 0, null);
        assertThat(s.striker()).isEqualTo(b);
        assertThat(s.bowler()).isNull();
        assertThat(MatchState.overs(s.legalBalls())).isEqualTo("1.0");
    }

    @Test
    void oversAndRunRate() {
        assertThat(MatchState.runRate(0, 0)).isZero();
        bowl(0, 1, Ball.WIDE);
        assertThat(MatchState.runRate(s.runs(), s.legalBalls())).isZero();
        assertThat(MatchState.overs(40)).isEqualTo("6.4");
        assertThat(MatchState.runRate(68, 40)).isEqualTo(10.2);
    }

    @Test
    void allOutMidOverEndsTheInningsAndSetsTheTarget() {
        bowl(4, 0, null);
        for (int i = 0; i < 10; i++) wicket();
        assertThat(s.wickets()).isEqualTo(10);
        assertThat(s.legalBalls()).isEqualTo(11);
        assertThat(s.inningsComplete()).isTrue();
        assertThat(s.openOver()).isEqualTo(new MatchState.OverRef(1, 2, 1));
        bowl(0, 0, null);
        assertThat(s.innings()).isEqualTo(2);
        assertThat(s.target()).isEqualTo(5);
        assertThat(s.wickets()).isZero();
    }

    @Test
    void passingTheTargetEndsTheGameAndTheNextGameStarts() {
        for (int i = 0; i < 10; i++) wicket();
        bowl(0, 1, Ball.WIDE);
        assertThat(s.target()).isEqualTo(1);
        assertThat(s.inningsComplete()).isTrue();
        assertThat(s.openOver()).isEqualTo(new MatchState.OverRef(2, 1, 1));
        bowl(0, 0, null);
        assertThat(s.gameNo()).isEqualTo(2);
        assertThat(s.innings()).isEqualTo(1);
        assertThat(s.target()).isNull();
    }

    @Test
    void openOverIsTheNextOneThatHasNotStarted() {
        assertThat(s.openOver().over()).isEqualTo(1);
        bowl(0, 1, Ball.WIDE);
        assertThat(s.openOver().over()).isEqualTo(2);
        for (int i = 0; i < 6; i++) bowl(0, 0, null);
        assertThat(s.openOver().over()).isEqualTo(2);
        for (int i = 0; i < 18 * 6 + 1; i++) bowl(0, 0, null);
        assertThat(s.openOver()).isNull();
    }

    @Test
    void generatedMatchesRespectBowlingLimitsAndInningsRules() {
        var gen = new BallGenerator(new Random(7));
        var match = new MatchState("Coastal Chargers", "Highland Hawks", 1);
        Map<String, Integer> overs = new HashMap<>();
        String lastBowler = null, lastKey = "";
        for (int i = 0; i < 20_000; i++) {
            Ball b = gen.next(match, i + 1, 0);
            String key = b.gameNo() + "/" + b.innings();
            if (!key.equals(lastKey)) {
                overs.clear();
                lastBowler = null;
                lastKey = key;
            }
            if (match.upcoming().ballsInCurrentOver() == 0) {
                assertThat(b.bowler()).isNotEqualTo(lastBowler);
                assertThat(overs.merge(b.bowler(), 1, Integer::sum)).isLessThanOrEqualTo(4);
                lastBowler = b.bowler();
            }
            match.apply(b);
            assertThat(match.wickets()).isLessThanOrEqualTo(10);
            assertThat(match.legalBalls()).isLessThanOrEqualTo(120);
        }
        assertThat(match.gameNo()).isGreaterThan(20);
    }

    @Test
    void sameSeedSameMatch() {
        var a = new BallGenerator(new Random(5));
        var b = new BallGenerator(new Random(5));
        var one = new MatchState("Coastal Chargers", "Highland Hawks", 1);
        var two = new MatchState("Coastal Chargers", "Highland Hawks", 1);
        for (int i = 0; i < 300; i++) {
            Ball x = a.next(one, i + 1, 0), y = b.next(two, i + 1, 0);
            assertThat(x).isEqualTo(y);
            one.apply(x);
            two.apply(y);
        }
    }
}
