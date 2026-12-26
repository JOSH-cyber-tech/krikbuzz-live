package com.krikbuzz.commentary;

import com.krikbuzz.common.AppProps;
import com.krikbuzz.llm.LlmClient;
import com.krikbuzz.match.BallBowled;
import com.krikbuzz.match.engine.Ball;
import com.krikbuzz.stream.EventBus;
import com.krikbuzz.stream.Hub;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Writes one line per ball, away from the tick thread. The model queue is small on purpose: when it is full,
 * balls go straight to a template so nothing piles up.
 */
@Service
public class CommentaryService {
    public record Commentary(String type, long ballSeq, String text) {}

    private static final Logger log = LoggerFactory.getLogger(CommentaryService.class);
    private static final Duration TIMEOUT = Duration.ofMillis(2000);
    private static final long STALE_MS = 5000;
    private static final String SYSTEM = """
            You are a cricket commentator. Write ONE short, lively line (at most 18 words) about the single delivery
            in the JSON you are given. Use only what is in it. Do not mention scores, totals, overs or anything else
            about the match. Plain text, no quotes.""";

    private final ModelBudget budget;
    private final LlmClient llm;
    private final Hub hub;
    private final EventBus bus;
    private final JdbcClient db;
    private final JsonMapper json;
    private final ExecutorService templates = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(5000), Thread.ofPlatform().name("commentary-template").daemon().factory(),
            new ThreadPoolExecutor.DiscardOldestPolicy());
    private final ExecutorService model;

    CommentaryService(LlmClient llm, Hub hub, EventBus bus, JdbcClient db, JsonMapper json, AppProps props) {
        this.budget = new ModelBudget(props.llm().commentaryPerMinute());
        this.llm = llm;
        this.hub = hub;
        this.bus = bus;
        this.db = db;
        this.json = json;
        this.model = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(20),
                Thread.ofPlatform().name("commentary-llm-", 0).daemon().factory(),
                (task, pool) -> templates.execute(((Job) task).asTemplate()));
    }

    @EventListener
    void onBall(BallBowled event) {
        var job = new Job(event.matchId(), event.ball(), llm.enabled(), System.currentTimeMillis());
        (llm.enabled() ? model : templates).execute(job);
    }

    private record Line(String text, String source) {}

    private final class Job implements Runnable {
        private final String matchId;
        private final Ball ball;
        private final boolean useModel;
        private final long queuedAt;

        Job(String matchId, Ball ball, boolean useModel, long queuedAt) {
            this.matchId = matchId;
            this.ball = ball;
            this.useModel = useModel;
            this.queuedAt = queuedAt;
        }

        Job asTemplate() {
            return new Job(matchId, ball, false, queuedAt);
        }

        @Override
        public void run() {
            try {
                Line line = write();
                int stored = db.sql("insert into commentary (match_id, seq, text, source) values (?,?,?,?) on conflict do nothing")
                        .params(matchId, ball.seq(), line.text(), line.source()).update();
                if (stored == 1) bus.event(matchId, new Commentary("commentary", ball.seq(), line.text()));
            } catch (RuntimeException e) {
                log.warn("Commentary for ball {} failed: {}", ball.seq(), e.getMessage());
            }
        }

        private Line write() {
            // No model call for an empty stadium or a line that would arrive too late.
            boolean bigMoment = ball.wicketType() != null || ball.batRuns() >= 4;
            if (useModel && System.currentTimeMillis() - queuedAt < STALE_MS && hub.fansConnected(matchId)
                    && budget.take(bigMoment)) {
                var reply = llm.complete(SYSTEM, json.writeValueAsString(facts()), null, TIMEOUT)
                        .map(t -> t.lines().findFirst().orElse("").strip())
                        .filter(t -> !t.isEmpty() && t.length() <= 200 && Grounding.holds(t, ball));
                if (reply.isPresent()) return new Line(reply.get(), "llm");
            }
            return new Line(Templates.line(ball), "template");
        }

        private LinkedHashMap<String, Object> facts() {
            var facts = new LinkedHashMap<String, Object>();
            facts.put("bowler", ball.bowler());
            facts.put("batter", ball.striker());
            facts.put("runsOffBat", ball.batRuns());
            facts.put("extraType", ball.extraType());
            facts.put("extraRuns", ball.extraRuns());
            facts.put("wicket", ball.wicketType());
            facts.put("playerOut", ball.playerOut());
            return facts;
        }
    }

    @PreDestroy
    void stop() {
        model.shutdownNow();
        templates.shutdownNow();
    }
}
