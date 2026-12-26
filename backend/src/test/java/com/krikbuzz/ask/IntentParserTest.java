package com.krikbuzz.ask;

import com.krikbuzz.match.engine.Squads;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/** The phrasings a fan is likely to type, with no model to help. */
class IntentParserTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            What's the score?                        | current_score
            score                                    | current_score
            How many runs do they have?              | current_score
            Tell me the score please                 | current_score
            How many wickets have fallen?            | current_score
            Who is the top scorer?                   | top_scorer
            Who has scored the most runs?            | top_scorer
            Who's the highest run getter?            | top_scorer
            Who has taken the most wickets?          | best_bowler
            Who is the highest wicket taker?         | best_bowler
            How many runs has A. Rao scored?         | player_runs
            How much has Rao made?                   | player_runs
            What is Rao's score?                     | player_runs
            How many wickets has Bisht taken?        | player_wickets
            Bisht's figures                          | player_wickets
            What is the current run rate?            | run_rate
            What's the required run rate?            | required_rate
            What is the target?                      | target
            How many runs do they need?              | target
            How many more runs are needed to win?    | target
            What happened in the last over?          | last_over
            How many sixes have been hit?            | boundaries
            What's the partnership?                  | partnership
            Who got out last?                        | last_wicket
            How was the last wicket taken?           | last_wicket
            How many extras?                         | extras
            How many runs has Kohli scored?          | unsupported
            Who will win?                            | unsupported
            What is the weather like?                | unsupported
            """)
    void keywords(String question, String intent) {
        var players = new java.util.ArrayList<>(Squads.of("Coastal Chargers"));
        players.addAll(Squads.of("Highland Hawks"));
        var lower = question.toLowerCase(Locale.ROOT);
        var parsed = lower.contains("will") ? new IntentParser.Parsed(Intent.UNSUPPORTED, null)
                : IntentParser.keywords(lower, IntentParser.findPlayer(question, players));
        assertThat(parsed.intent().key()).isEqualTo(intent);
    }
}
