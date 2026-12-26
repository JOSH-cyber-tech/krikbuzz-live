package com.krikbuzz.match.engine;

/** One delivery exactly as stored. overNo and ballInOver are 1-based; extraType and wicketType may be null. */
public record Ball(long seq, int gameNo, int innings, int overNo, int ballInOver, String striker, String nonStriker,
                   String bowler, int batRuns, int extraRuns, String extraType, String wicketType, String playerOut,
                   long createdAtMillis) {
    public static final String WIDE = "wide", NO_BALL = "noball", BYE = "bye", LEG_BYE = "legbye";
    public static final String RUN_OUT = "runout";

    public boolean legal() {
        return !WIDE.equals(extraType) && !NO_BALL.equals(extraType);
    }

    public int totalRuns() {
        return batRuns + extraRuns;
    }
}
