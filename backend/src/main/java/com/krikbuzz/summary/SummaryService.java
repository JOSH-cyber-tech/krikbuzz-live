package com.krikbuzz.summary;

import com.krikbuzz.llm.LlmClient;
import com.krikbuzz.match.BallBowled;
import com.krikbuzz.match.MatchService;
import com.krikbuzz.match.engine.MatchState;
import com.krikbuzz.stream.EventBus;
import jakarta.annotation.PreDestroy;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/** At the end of an innings: the server works out three facts; the model may only reword them. */
@Service
public class SummaryService {
    public record Summary(String type, int gameNo, int innings, String team, String score, List<String> highlights) {}

    private static final String SYSTEM = """
            Reword each of the cricket facts in the input as one short, lively highlight. Keep every name and number
            exactly as given, as digits. Add no other numbers or facts. Reply with JSON {"highlights": [...]} with one
            string per fact, in the same order.""";
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private final LlmClient llm;
    private final JdbcClient db;
    private final MatchService matches;
    private final EventBus bus;
    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(Thread.ofPlatform().name("summary").daemon().factory());

    SummaryService(LlmClient llm, JdbcClient db, MatchService matches, EventBus bus, StringRedisTemplate redis,
                   JsonMapper json) {
        this.llm = llm;
        this.db = db;
        this.matches = matches;
        this.bus = bus;
        this.redis = redis;
        this.json = json;
    }

    @EventListener
    void onBall(BallBowled event) {
        if (!event.inningsEnded()) return;
        worker.execute(() -> {
            try {
                var summary = build(event.matchId(), event.ball().gameNo(), event.ball().innings());
                redis.opsForValue().set(key(event.matchId()), json.writeValueAsString(summary), Duration.ofHours(1));
                bus.event(event.matchId(), summary);
            } catch (RuntimeException e) {
                LoggerFactory.getLogger(SummaryService.class).warn("Summary failed: {}", e.getMessage());
            }
        });
    }

    public static String key(String matchId) {
        return "krik:summary:" + matchId;
    }

    public Summary build(String matchId, int gameNo, int innings) {
        var match = matches.require(matchId);
        String where = " from balls where match_id = ? and game_no = ? and innings = ? ";
        record Line(String name, int a, int b) {}
        var total = db.sql("select '' as name, coalesce(sum(bat_runs + extra_runs),0) as a, count(wicket_type) as b" + where)
                .params(matchId, gameNo, innings).query(Line.class).single();
        int legal = db.sql("select count(*)" + where + "and (extra_type is null or extra_type not in ('wide','noball'))")
                .params(matchId, gameNo, innings).query(Integer.class).single();
        var batter = db.sql("select striker as name, sum(bat_runs) as a, count(*) filter (where extra_type is distinct from 'wide') as b"
                        + where + "group by striker order by a desc, b limit 1")
                .params(matchId, gameNo, innings).query(Line.class).single();
        var bowler = db.sql("select bowler as name, count(wicket_type) filter (where wicket_type <> 'runout') as a, "
                        + "sum(case when extra_type in ('bye','legbye') then 0 else bat_runs + extra_runs end) as b"
                        + where + "group by bowler order by a desc, b limit 1")
                .params(matchId, gameNo, innings).query(Line.class).single();
        var over = db.sql("select '' as name, over_no as a, sum(bat_runs + extra_runs) as b" + where
                        + "group by over_no order by b desc, a limit 1")
                .params(matchId, gameNo, innings).query(Line.class).single();
        List<String> facts = List.of(
                "%s top-scored with %d off %d balls.".formatted(batter.name(), batter.a(), batter.b()),
                "%s was the pick of the bowlers with %d for %d.".formatted(bowler.name(), bowler.a(), bowler.b()),
                "The biggest over was over %d, which went for %d.".formatted(over.a(), over.b()));
        return new Summary("innings_summary", gameNo, innings, innings == 1 ? match.teamA() : match.teamB(),
                "%d/%d (%s)".formatted(total.a(), total.b(), MatchState.overs(legal)), phrase(facts));
    }

    /** A rewording is used only if it carries exactly the same numbers as its fact. */
    List<String> phrase(List<String> facts) {
        var reply = llm.complete(SYSTEM, json.writeValueAsString(Map.of("facts", facts)),
                Map.of("type", "object", "properties", Map.of("highlights",
                                Map.of("type", "array", "items", Map.of("type", "string"))),
                        "required", List.of("highlights"), "additionalProperties", false),
                Duration.ofSeconds(5));
        JsonNode lines;
        try {
            lines = reply.map(text -> json.readTree(text).path("highlights")).orElse(null);
        } catch (RuntimeException e) {
            lines = null;
        }
        var out = new ArrayList<String>();
        for (int i = 0; i < facts.size(); i++) {
            String reworded = lines == null || lines.size() != facts.size() ? "" : lines.get(i).asString("");
            boolean faithful = !reworded.isBlank() && reworded.length() <= 200
                    && numbers(reworded).equals(numbers(facts.get(i)));
            out.add(faithful ? reworded : facts.get(i));
        }
        return out;
    }

    private static Set<String> numbers(String s) {
        var found = new HashSet<String>();
        var m = NUMBER.matcher(s);
        while (m.find()) found.add(m.group());
        return found;
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
