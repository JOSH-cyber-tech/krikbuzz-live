package com.krikbuzz.match;

import com.krikbuzz.match.engine.Ball;
import com.krikbuzz.match.engine.MatchState;

import java.util.List;

/** Work that must commit together with a ball. Returns events to publish after the commit. */
public interface BallHook {
    List<Object> onBall(String matchId, Ball ball, MatchState.Effect effect);
}
