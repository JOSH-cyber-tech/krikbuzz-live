package com.krikbuzz.commentary;

import com.krikbuzz.match.engine.Ball;

/** The lines used whenever the model is unavailable, so every ball still gets one. */
public final class Templates {
    private Templates() {}

    private static final String[] DOT = {"{s} defends, no run.", "Tight from {b}. Dot ball.", "Nothing doing, {s} can't find a gap.",
            "{b} keeps it quiet.", "Straight to the fielder."};
    private static final String[] ONE = {"{s} works it away for one.", "Quick single taken by {s}.", "Nudged into the gap, one run.",
            "{s} rotates the strike."};
    private static final String[] TWO = {"Good running, {s} comes back for two.", "Placed into the deep for a couple.",
            "Two more to {s}."};
    private static final String[] THREE = {"Superb running, three taken.", "{s} pushes hard and gets three."};
    private static final String[] FOUR = {"FOUR! {s} finds the rope.", "Cracked away by {s} for four!",
            "That races to the boundary off {b}.", "Timed to perfection. Four runs."};
    private static final String[] SIX = {"SIX! {s} launches {b} into the stands.", "That is enormous from {s}!",
            "High, handsome and all the way. Six!"};
    private static final String[] WICKET = {"OUT! {o} has to go.", "That's the breakthrough, {o} is gone.",
            "Big moment: {o} departs.", "{o} walks back and {b}'s side are delighted."};
    private static final String[] WIDE = {"Wide from {b}.", "{b} strays, and the umpire stretches out the arms.",
            "Too wide, an extra to the total."};
    private static final String[] NO_BALL = {"No ball! Free hit coming up.", "{b} oversteps, and there's a free hit."};
    private static final String[] BYE = {"Byes, it beats everyone.", "They scamper a bye.", "Past the keeper for byes."};
    private static final String[] LEG_BYE = {"Off the pads for leg byes.", "Leg byes taken.", "It clips the pad and they run."};

    public static String line(Ball ball) {
        String[] options;
        if (ball.wicketType() != null) options = WICKET;
        else if (ball.extraType() != null) options = switch (ball.extraType()) {
            case Ball.WIDE -> WIDE;
            case Ball.NO_BALL -> NO_BALL;
            case Ball.BYE -> BYE;
            default -> LEG_BYE;
        };
        else options = switch (ball.batRuns()) {
            case 0 -> DOT;
            case 1 -> ONE;
            case 2 -> TWO;
            case 3 -> THREE;
            case 4 -> FOUR;
            default -> SIX;
        };
        return options[(int) (ball.seq() % options.length)]
                .replace("{s}", ball.striker()).replace("{b}", ball.bowler())
                .replace("{o}", ball.playerOut() == null ? ball.striker() : ball.playerOut());
    }
}
