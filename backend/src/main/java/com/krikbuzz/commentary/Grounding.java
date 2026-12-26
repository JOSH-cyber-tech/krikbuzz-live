package com.krikbuzz.commentary;

import com.krikbuzz.match.engine.Ball;
import com.krikbuzz.match.engine.Squads;

import java.util.Locale;
import java.util.regex.Pattern;

/** A model's line is used only if it claims nothing the delivery does not show. */
public final class Grounding {
    private Grounding() {}

    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final Pattern DISMISSAL = Pattern.compile("\\b(wicket|caught|lbw|stumped|dismissed|is out|run out)\\b|\\bout!");

    public static boolean holds(String line, Ball ball) {
        String text = line.toLowerCase(Locale.ROOT);
        var numbers = NUMBER.matcher(text);
        while (numbers.find()) {
            String n = numbers.group();
            if (!n.equals(String.valueOf(ball.batRuns())) && !n.equals(String.valueOf(ball.extraRuns()))
                    && !n.equals(String.valueOf(ball.totalRuns()))) {
                return false;
            }
        }
        if (ball.batRuns() != 6 && says(text, "six")) return false;
        if (ball.batRuns() != 4 && ball.extraRuns() != 4 && (says(text, "four") || says(text, "boundary"))) return false;
        if (ball.wicketType() == null && DISMISSAL.matcher(text).find()) return false;
        for (String player : Squads.everyone()) {
            if (player.equals(ball.striker()) || player.equals(ball.bowler()) || player.equals(ball.playerOut())) continue;
            if (says(text, player.substring(player.lastIndexOf(' ') + 1).toLowerCase(Locale.ROOT))) return false;
        }
        return true;
    }

    private static boolean says(String text, String word) {
        return Pattern.compile("\\b" + Pattern.quote(word) + "\\b").matcher(text).find();
    }
}
