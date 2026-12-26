package com.krikbuzz.match;

import com.krikbuzz.common.ApiException;
import com.krikbuzz.common.AppProps;
import com.krikbuzz.match.engine.Ball;
import com.krikbuzz.match.engine.BallGenerator;
import com.krikbuzz.match.engine.MatchState;
import com.krikbuzz.stream.EventBus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

@Service
public class MatchService {
    public record Match(String id, String teamA, String teamB, String status, int gameNo, long lastSeq) {}

    private final JdbcClient db;
    private final TransactionTemplate tx;
    private final BallRepo balls;
    private final MatchLocks locks;
    private final EventBus bus;
    private final List<BallHook> hooks;
    private final ApplicationEventPublisher events;
    private final BallGenerator generator;
    private final Map<String, MatchState> states = new ConcurrentHashMap<>();

    MatchService(JdbcClient db, TransactionTemplate tx, BallRepo balls, MatchLocks locks, EventBus bus,
                 List<BallHook> hooks, ApplicationEventPublisher events, AppProps props) {
        this.db = db;
        this.tx = tx;
        this.balls = balls;
        this.locks = locks;
        this.bus = bus;
        this.hooks = hooks;
        this.events = events;
        this.generator = new BallGenerator(props.simSeed() == null ? new Random() : new Random(props.simSeed()));
    }

    public List<Match> matches() {
        return db.sql("select * from matches order by id = 'demo' desc, id").query(Match.class).list();
    }

    public Match require(String matchId) {
        return db.sql("select * from matches where id = ?").param(matchId).query(Match.class).optional()
                .orElseThrow(() -> ApiException.notFound("Unknown match"));
    }

    /** Runs {@code body} on an up-to-date state while no ball can be bowled on this instance. */
    public <T> T read(String matchId, Function<MatchState, T> body) {
        require(matchId);
        return locks.read(matchId, () -> body.apply(refresh(matchId)));
    }

    /** Like {@link #read}, and no other instance can bowl meanwhile. */
    public <T> T exclusive(String matchId, Function<MatchState, T> body) {
        require(matchId);
        return locks.write(matchId, () -> body.apply(refresh(matchId)));
    }

    public Messages.Scoreboard scoreboard(String matchId) {
        String status = require(matchId).status();
        return read(matchId, s -> Messages.Scoreboard.of(matchId, status, s));
    }

    /** Bowls one delivery. The scheduled tick and admin simulate both come through here. */
    public long bowl(String matchId) {
        return exclusive(matchId, state -> {
            Ball ball = generator.next(state, state.lastSeq() + 1, System.currentTimeMillis());
            MatchState.Effect effect = state.effectOf(ball);
            List<Object> after = tx.execute(status -> {
                long stored = db.sql("select last_seq from matches where id = ? for update")
                        .param(matchId).query(Long.class).single();
                if (stored != ball.seq() - 1) {
                    throw new IllegalStateException("Another writer moved " + matchId + " to " + stored);
                }
                db.sql("update matches set last_seq = ?, game_no = ? where id = ?")
                        .params(ball.seq(), ball.gameNo(), matchId).update();
                balls.insert(matchId, ball);
                var out = new ArrayList<>();
                for (BallHook hook : hooks) out.addAll(hook.onBall(matchId, ball, effect));
                return out;
            });
            state.apply(ball);
            bus.ball(matchId, ball.seq(), Messages.BallMessage.of(matchId, ball, state.runs(), state.wickets(),
                    state.legalBalls(), null));
            bus.event(matchId, Messages.Scoreboard.of(matchId, "live", state));
            after.forEach(e -> bus.event(matchId, e));
            events.publishEvent(new BallBowled(matchId, ball, effect.overEnded(), effect.inningsEnded()));
            return ball.seq();
        });
    }

    /** Brings the cached state level with the database. Call only while holding the match lock. */
    private MatchState refresh(String matchId) {
        Match m = require(matchId);
        MatchState s = states.get(matchId);
        if (s == null || s.lastSeq() > m.lastSeq()) {
            s = new MatchState(m.teamA(), m.teamB(), m.gameNo());
            for (Ball b : balls.raw(matchId, m.gameNo(), 0)) s.apply(b);
            states.put(matchId, s);
        } else if (s.lastSeq() < m.lastSeq()) {
            try {
                for (Ball b : balls.raw(matchId, s.gameNo(), s.lastSeq())) s.apply(b);
            } catch (RuntimeException e) {
                states.remove(matchId);
                throw e;
            }
        }
        return s;
    }

    /** Drops cached state so it is rebuilt from the balls table, as after a restart. */
    public void forget(String matchId) {
        states.remove(matchId);
    }
}
