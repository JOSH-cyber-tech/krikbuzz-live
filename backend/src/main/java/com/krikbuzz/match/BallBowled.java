package com.krikbuzz.match;

import com.krikbuzz.match.engine.Ball;

/** Raised after a ball is committed and published. Listeners must return quickly. */
public record BallBowled(String matchId, Ball ball, boolean overEnded, boolean inningsEnded) {}
