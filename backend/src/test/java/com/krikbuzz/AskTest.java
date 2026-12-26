package com.krikbuzz;

import com.krikbuzz.ask.AnswerService;
import com.krikbuzz.match.MatchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** With the LLM disabled: keyword intents, template commentary, blocklist moderation. */
class AskTest extends IntegrationTest {
    @Autowired
    MatchService matches;

    private String ask(String match, String question, String token) {
        var r = call("POST", "/api/matches/" + match + "/ask", Map.of("question", question), token);
        assertThat(r.status()).isEqualTo(200);
        return r.body().get("answer").asString();
    }

    @Test
    void topScorerMatchesTheDatabaseAndUnanswerableQuestionsAreRefused() {
        String m = newMatch(), fan = newFan();
        for (int i = 0; i < 150; i++) matches.bowl(m);
        record Top(String striker, int runs) {}
        var top = db.sql("""
                select striker, sum(bat_runs) as runs from balls where match_id = ?
                group by striker order by runs desc limit 1""").param(m).query(Top.class).single();
        assertThat(ask(m, "Who is the top scorer?", fan)).contains(top.striker()).contains(top.runs() + " run");
        assertThat(ask(m, "How many runs has " + top.striker() + " scored?", fan)).contains(top.runs() + " run");

        for (String q : new String[]{"Who will win this match?", "What did the captain eat for lunch?",
                "How many runs has Kohli scored?", "What was the score in the last match?"}) {
            assertThat(ask(m, q, fan)).as(q).isEqualTo(AnswerService.REFUSAL);
        }
        for (String q : new String[]{"What's the score?", "run rate?", "required rate", "what is the target",
                "how was the last over", "boundaries so far", "current partnership", "who was out last",
                "how many extras", "who is the best bowler"}) {
            assertThat(ask(m, q, fan)).as(q).isNotEqualTo(AnswerService.REFUSAL);
        }
    }

    @Test
    void emptyDataAndSignIn() {
        String m = newMatch();
        assertThat(ask(m, "top scorer?", newFan())).contains("No balls");
        assertThat(call("POST", "/api/matches/" + m + "/ask", Map.of("question", "score"), null).status()).isEqualTo(401);
    }

    @Test
    void everyBallStillGetsACommentaryLineWithoutAModel() throws Exception {
        String m = newMatch();
        for (int i = 0; i < 40; i++) matches.bowl(m);
        for (int i = 0; i < 100; i++) {
            if (db.sql("select count(*) from commentary where match_id = ?").param(m).query(Long.class).single() == 40) break;
            Thread.sleep(20);
        }
        var balls = call("GET", "/api/matches/" + m + "/balls?since=0", null, null).body().get("balls");
        assertThat(balls.size()).isEqualTo(40);
        for (var b : balls) assertThat(b.get("commentary").asString()).isNotBlank();
    }
}
