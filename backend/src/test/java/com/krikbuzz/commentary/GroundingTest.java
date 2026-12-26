package com.krikbuzz.commentary;

import com.krikbuzz.match.engine.Ball;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GroundingTest {
    private final Ball single = new Ball(1, 1, 1, 1, 1, "A. Rao", "V. Iyer", "H. Bisht", 1, 0, null, null, null, 0);

    @Test
    void linesThatInventThingsAreRejected() {
        assertThat(Grounding.holds("Rao nudges it away for 1.", single)).isTrue();
        assertThat(Grounding.holds("Quick single off Bisht.", single)).isTrue();
        for (String bad : new String[]{"Rao smashes a six!", "That is four more.", "Rao moves to 50.",
                "Big wicket for Bisht!", "Thakur fields it well."}) {
            assertThat(Grounding.holds(bad, single)).as(bad).isFalse();
        }
    }
}
