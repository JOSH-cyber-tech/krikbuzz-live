package com.krikbuzz.ask;

import java.util.Locale;

public enum Intent {
    CURRENT_SCORE, TOP_SCORER, PLAYER_RUNS, BEST_BOWLER, PLAYER_WICKETS, RUN_RATE, REQUIRED_RATE, TARGET,
    LAST_OVER, BOUNDARIES, PARTNERSHIP, LAST_WICKET, EXTRAS, UNSUPPORTED;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    static Intent of(String key) {
        for (Intent i : values()) if (i.key().equals(key)) return i;
        return UNSUPPORTED;
    }
}
