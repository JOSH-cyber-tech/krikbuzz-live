package com.krikbuzz.predict;

import java.util.List;

/** Exact bucket 10 points, the neighbouring one 3, otherwise nothing. */
public final class Buckets {
    public static final List<String> ALL = List.of("0-5", "6-10", "11+");

    private Buckets() {}

    public static String of(int runs) {
        return runs <= 5 ? ALL.get(0) : runs <= 10 ? ALL.get(1) : ALL.get(2);
    }

    public static int points(String picked, String actual) {
        int distance = Math.abs(ALL.indexOf(picked) - ALL.indexOf(actual));
        return distance == 0 ? 10 : distance == 1 ? 3 : 0;
    }
}
