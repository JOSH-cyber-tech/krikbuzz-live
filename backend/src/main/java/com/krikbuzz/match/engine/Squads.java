package com.krikbuzz.match.engine;

import java.util.List;
import java.util.Map;

/** Fictional teams. Batting order is list order; the last six players bowl. */
public final class Squads {
    private Squads() {}

    private static final Map<String, List<String>> TEAMS = Map.of(
            "Coastal Chargers", List.of("A. Rao", "V. Iyer", "S. Menon", "D. Pillai", "R. Shetty",
                    "N. Kamath", "J. D'Souza", "K. Mehta", "P. Naik", "F. Sheikh", "T. Bose"),
            "Highland Hawks", List.of("M. Thakur", "H. Bisht", "G. Rawat", "B. Negi", "I. Chauhan",
                    "O. Lepcha", "U. Gurung", "Y. Dogra", "C. Sangma", "L. Bhutia", "E. Wangchuk"));

    public static List<String> of(String team) {
        var squad = TEAMS.get(team);
        if (squad == null) throw new IllegalStateException("No squad for " + team);
        return squad;
    }

    public static List<String> everyone() {
        return TEAMS.values().stream().flatMap(List::stream).toList();
    }

    public static List<String> bowlers(String team) {
        return of(team).subList(5, 11);
    }
}
