package com.krikbuzz.ask;

import com.krikbuzz.match.MatchService;
import com.krikbuzz.match.engine.MatchState;
import com.krikbuzz.match.engine.Squads;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Every number here comes from our own query over the current game and goes into a fixed sentence. */
@Service
public class AnswerService {
    public static final String REFUSAL = "I can't answer that from the match data.";
    private static final String NO_BALLS = "No balls have been bowled in this game yet.";
    private static final String LEGAL = "(extra_type is null or extra_type not in ('wide','noball'))";
    private static final String BOWLER_RUNS = "sum(case when extra_type in ('bye','legbye') then 0 else bat_runs + extra_runs end)";
    private static final String BOWLER_WICKETS = "count(wicket_type) filter (where wicket_type <> 'runout')";

    private final JdbcClient db;
    private final MatchService matches;
    private final IntentParser parser;

    AnswerService(JdbcClient db, MatchService matches, IntentParser parser) {
        this.db = db;
        this.matches = matches;
        this.parser = parser;
    }

    private record Game(String matchId, int gameNo, int innings, String batting) {}

    private record Totals(int runs, int wickets, int legal) {}

    private record Figures(String name, int runs, int balls, int wickets) {}

    public String answer(String matchId, String question) {
        var match = matches.require(matchId);
        var players = new ArrayList<>(Squads.of(match.teamA()));
        players.addAll(Squads.of(match.teamB()));
        var parsed = parser.parse(question, players);
        if (parsed.intent() == Intent.UNSUPPORTED) return REFUSAL;
        String player = parsed.player();
        if (player == null && (parsed.intent() == Intent.PLAYER_RUNS || parsed.intent() == Intent.PLAYER_WICKETS)) {
            return REFUSAL;
        }
        Integer innings = db.sql("select innings from balls where match_id = ? and game_no = ? order by seq desc limit 1")
                .params(matchId, match.gameNo()).query(Integer.class).optional().orElse(null);
        if (innings == null) return NO_BALLS;
        var g = new Game(matchId, match.gameNo(), innings, innings == 1 ? match.teamA() : match.teamB());
        return switch (parsed.intent()) {
            case CURRENT_SCORE -> currentScore(g);
            case TOP_SCORER -> topScorer(g);
            case PLAYER_RUNS -> playerRuns(g, player);
            case BEST_BOWLER -> bestBowler(g);
            case PLAYER_WICKETS -> playerWickets(g, player);
            case RUN_RATE -> {
                var t = totals(g, g.innings());
                yield "%s are scoring at %.2f runs an over.".formatted(g.batting(), MatchState.runRate(t.runs(), t.legal()));
            }
            case REQUIRED_RATE -> requiredRate(g);
            case TARGET -> target(g);
            case LAST_OVER -> lastOver(g);
            case BOUNDARIES -> boundaries(g, player);
            case PARTNERSHIP -> partnership(g);
            case LAST_WICKET -> lastWicket(g);
            case EXTRAS -> extras(g);
            case UNSUPPORTED -> REFUSAL;
        };
    }

    private Totals totals(Game g, int innings) {
        return db.sql("select coalesce(sum(bat_runs + extra_runs),0) as runs, count(wicket_type) as wickets, "
                        + "count(*) filter (where " + LEGAL + ") as legal from balls where match_id = ? and game_no = ? and innings = ?")
                .params(g.matchId(), g.gameNo(), innings).query(Totals.class).single();
    }

    private String currentScore(Game g) {
        var t = totals(g, g.innings());
        String s = "%s are %d/%d after %s overs.".formatted(g.batting(), t.runs(), t.wickets(), MatchState.overs(t.legal()));
        return g.innings() == 2 ? s + " " + target(g) : s;
    }

    private String target(Game g) {
        if (g.innings() == 1) return "There is no target yet: this is the first innings.";
        int target = totals(g, 1).runs() + 1;
        var t = totals(g, 2);
        int need = target - t.runs(), left = MatchState.OVERS * 6 - t.legal();
        if (need <= 0) return "The target of %d has been reached.".formatted(target);
        return "The target is %d: %s from %s needed.".formatted(target, count(need, "run"), count(left, "ball"));
    }

    private String requiredRate(Game g) {
        if (g.innings() == 1) return "There is no required rate in the first innings.";
        var t = totals(g, 2);
        int need = totals(g, 1).runs() + 1 - t.runs(), left = MatchState.OVERS * 6 - t.legal();
        if (need <= 0 || left <= 0) return "The chase is over, so there is no required rate.";
        return "%s need %.2f runs an over.".formatted(g.batting(), need * 6.0 / left);
    }

    private List<Figures> batting(Game g) {
        return db.sql("""
                        select striker as name, sum(bat_runs) as runs,
                          count(*) filter (where extra_type is distinct from 'wide') as balls, 0 as wickets
                        from balls where match_id = ? and game_no = ? group by striker order by runs desc, balls, name""")
                .params(g.matchId(), g.gameNo()).query(Figures.class).list();
    }

    private List<Figures> bowling(Game g) {
        return db.sql("select bowler as name, " + BOWLER_RUNS + " as runs, count(*) filter (where " + LEGAL + ") as balls, "
                        + BOWLER_WICKETS + " as wickets from balls where match_id = ? and game_no = ? "
                        + "group by bowler order by wickets desc, runs, name")
                .params(g.matchId(), g.gameNo()).query(Figures.class).list();
    }

    private String topScorer(Game g) {
        var all = batting(g);
        int best = all.getFirst().runs();
        var top = all.stream().filter(f -> f.runs() == best).toList();
        if (top.size() == 1) {
            return "%s is the top scorer with %s off %s.".formatted(top.getFirst().name(), count(best, "run"),
                    count(top.getFirst().balls(), "ball"));
        }
        return "%s are tied as top scorers with %s each.".formatted(names(top), count(best, "run"));
    }

    private String playerRuns(Game g, String player) {
        return batting(g).stream().filter(f -> f.name().equals(player)).findFirst()
                .map(f -> "%s has %s off %s.".formatted(player, count(f.runs(), "run"), count(f.balls(), "ball")))
                .orElse("%s has not faced a ball in this game.".formatted(player));
    }

    private String bestBowler(Game g) {
        var all = bowling(g);
        var first = all.getFirst();
        var top = all.stream().filter(f -> f.wickets() == first.wickets() && f.runs() == first.runs()).toList();
        String figures = "%s for %s".formatted(count(first.wickets(), "wicket"), count(first.runs(), "run"));
        return top.size() == 1 ? "%s is the best bowler with %s.".formatted(first.name(), figures)
                : "%s are level as the best bowlers with %s each.".formatted(names(top), figures);
    }

    private String playerWickets(Game g, String player) {
        return bowling(g).stream().filter(f -> f.name().equals(player)).findFirst()
                .map(f -> "%s has %s for %s from %s overs.".formatted(player, count(f.wickets(), "wicket"),
                        count(f.runs(), "run"), MatchState.overs(f.balls())))
                .orElse("%s has not bowled in this game.".formatted(player));
    }

    private String lastOver(Game g) {
        record Over(int over, int runs, int wickets) {}
        return db.sql("select over_no as over, sum(bat_runs + extra_runs) as runs, count(wicket_type) as wickets from balls "
                        + "where match_id = ? and game_no = ? and innings = ? group by over_no "
                        + "having count(*) filter (where " + LEGAL + ") = 6 order by over_no desc limit 1")
                .params(g.matchId(), g.gameNo(), g.innings()).query(Over.class).optional()
                .map(o -> "Over %d went for %s and %s.".formatted(o.over(), count(o.runs(), "run"), count(o.wickets(), "wicket")))
                .orElse("No over has been completed in this innings yet.");
    }

    private String boundaries(Game g, String player) {
        record Count(int fours, int sixes) {}
        String sql = "select count(*) filter (where bat_runs = 4) as fours, count(*) filter (where bat_runs = 6) as sixes "
                + "from balls where match_id = :m and game_no = :g and "
                + (player == null ? "innings = :i" : "striker = :p");
        var query = db.sql(sql).param("m", g.matchId()).param("g", g.gameNo());
        query = player == null ? query.param("i", g.innings()) : query.param("p", player);
        var c = query.query(Count.class).single();
        return "%s: %s and %s.".formatted(player == null ? g.batting() + " this innings" : player,
                count(c.fours(), "four"), c.sixes() == 1 ? "1 six" : c.sixes() + " sixes");
    }

    private String partnership(Game g) {
        var t = db.sql("select coalesce(sum(bat_runs + extra_runs),0) as runs, 0 as wickets, "
                        + "count(*) filter (where " + LEGAL + ") as legal from balls "
                        + "where match_id = :m and game_no = :g and innings = :i and seq > coalesce((select max(seq) from balls "
                        + "where match_id = :m and game_no = :g and innings = :i and wicket_type is not null), 0)")
                .param("m", g.matchId()).param("g", g.gameNo()).param("i", g.innings()).query(Totals.class).single();
        return "The current partnership is %s off %s.".formatted(count(t.runs(), "run"), count(t.legal(), "ball"));
    }

    private String lastWicket(Game g) {
        record Out(String playerOut, String wicketType, String bowler) {}
        return db.sql("select player_out, wicket_type, bowler from balls where match_id = ? and game_no = ? "
                        + "and wicket_type is not null order by seq desc limit 1")
                .params(g.matchId(), g.gameNo()).query(Out.class).optional()
                .map(o -> o.wicketType().equals("runout")
                        ? "The last wicket was %s, run out.".formatted(o.playerOut())
                        : "The last wicket was %s, %s, bowled by %s.".formatted(o.playerOut(),
                        o.wicketType().equals("bowled") ? "clean bowled" : o.wicketType(), o.bowler()))
                .orElse("No wicket has fallen in this game yet.");
    }

    private String extras(Game g) {
        record Extras(int wides, int noballs, int byes, int legbyes) {}
        var e = db.sql("""
                        select coalesce(sum(extra_runs) filter (where extra_type = 'wide'),0) as wides,
                          coalesce(sum(extra_runs) filter (where extra_type = 'noball'),0) as noballs,
                          coalesce(sum(extra_runs) filter (where extra_type = 'bye'),0) as byes,
                          coalesce(sum(extra_runs) filter (where extra_type = 'legbye'),0) as legbyes
                        from balls where match_id = ? and game_no = ? and innings = ?""")
                .params(g.matchId(), g.gameNo(), g.innings()).query(Extras.class).single();
        return "%s have received %d extras: wides %d, no balls %d, byes %d, leg byes %d.".formatted(g.batting(),
                e.wides() + e.noballs() + e.byes() + e.legbyes(), e.wides(), e.noballs(), e.byes(), e.legbyes());
    }

    private static String names(List<Figures> list) {
        return list.stream().map(Figures::name).collect(Collectors.joining(" and "));
    }

    private static String count(int n, String word) {
        return n + " " + word + (n == 1 ? "" : "s");
    }
}
