package com.krikbuzz.commentary;

/**
 * Commentary shares one API quota with moderation and Ask, so it may only use so many calls a minute. Wickets and
 * boundaries may use all of them, ordinary balls only half.
 */
final class ModelBudget {
    private final int perMinute;
    private long minute;
    private int used;

    ModelBudget(int perMinute) {
        this.perMinute = perMinute;
    }

    synchronized boolean take(boolean bigMoment) {
        long now = System.currentTimeMillis() / 60_000;
        if (now != minute) {
            minute = now;
            used = 0;
        }
        if (used >= (bigMoment ? perMinute : perMinute / 2)) return false;
        used++;
        return true;
    }
}
