package com.krikbuzz.chat;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Common English and Hinglish abuse, matched on whole words so ordinary words are left alone. */
@Component
public class Blocklist {
    private static final Set<String> WORDS = Set.of(
            "fuck", "fucker", "fucking", "fuk", "fck", "fcuk", "motherfucker", "mf", "stfu", "shit", "bullshit",
            "bitch", "bastard", "asshole", "arsehole", "dick", "dickhead", "cunt", "slut", "whore", "retard",
            "moron", "wanker", "prick", "scumbag", "nigger", "nigga", "faggot", "kys",
            "chutiya", "chutiye", "chutia", "chutiyapa", "bhosdike", "bhosadike", "bhosdi", "bhosdiwale", "bsdk",
            "bkl", "bc", "mc", "bkc", "madarchod", "maderchod", "mdrchd", "behenchod", "bhenchod", "benchod",
            "bhanchod", "gandu", "gaandu", "gaand", "lodu", "lauda", "lawda", "lavde", "lund", "randi", "harami",
            "haramzada", "haramkhor", "kamina", "kamine", "kutte", "kutiya", "chodu", "jhatu", "jhaatu", "bhadwa",
            "bhadwe", "bhadve", "tatti", "suar", "chinal",
            "चूतिया", "मादरचोद", "भेनचोद", "बहनचोद", "भोसड़ीके", "गांडू", "रंडी", "हरामी", "कमीने");
    private static final List<String> PHRASES = List.of("kill yourself", "go die", "teri maa ki", "teri ma ki", "maa ki aankh");
    private static final Set<String> SUFFIXES = Set.of("s", "es", "ed", "ing", "er", "ers", "y");
    private static final Map<Character, Character> LEET = Map.of('@', 'a', '$', 's', '0', 'o', '1', 'i', '3', 'e',
            '4', 'a', '5', 's', '7', 't', '!', 'i', '*', 'u');
    private static final Pattern SEPARATOR = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");
    private static final Pattern STRETCH = Pattern.compile("(.)\\1{2,}");

    public boolean isAbusive(String message) {
        String text = Normalizer.normalize(message, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        var words = new ArrayList<String>();
        var spelled = new StringBuilder();
        for (String chunk : text.split("\\s+")) {
            for (String word : SEPARATOR.split(unleet(chunk))) {
                if (word.isEmpty()) continue;
                words.add(word);
                // "f u c k" and "c.h.u" read as one word.
                if (word.length() == 1) spelled.append(word);
                else {
                    if (matches(spelled.toString())) return true;
                    spelled.setLength(0);
                }
            }
        }
        if (matches(spelled.toString()) || words.stream().anyMatch(this::matches)) return true;
        String joined = " " + String.join(" ", words) + " ";
        return PHRASES.stream().anyMatch(p -> joined.contains(" " + p + " "));
    }

    /** Digits and symbols stand in for letters only inside something that already has letters. */
    private static String unleet(String chunk) {
        String trimmed = chunk.replaceAll("[!*]+$", "");
        if (trimmed.chars().noneMatch(Character::isLetter)) return trimmed;
        var out = new StringBuilder(trimmed.length());
        for (char c : trimmed.toCharArray()) out.append(LEET.getOrDefault(c, c));
        return out.toString();
    }

    private boolean matches(String word) {
        if (word.length() < 2) return false;
        for (String form : List.of(word, STRETCH.matcher(word).replaceAll("$1$1"), STRETCH.matcher(word).replaceAll("$1"))) {
            if (WORDS.contains(form)) return true;
            for (String suffix : SUFFIXES) {
                if (form.length() > suffix.length() + 2 && form.endsWith(suffix)
                        && WORDS.contains(form.substring(0, form.length() - suffix.length()))) {
                    return true;
                }
            }
        }
        return false;
    }
}
