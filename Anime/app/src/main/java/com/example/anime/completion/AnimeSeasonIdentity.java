package com.example.anime.completion;

import java.text.Normalizer;
import java.util.Locale;

/** Exact title comparison for metadata: audio tags are disposable; seasons and parts are not. */
public final class AnimeSeasonIdentity {
    private AnimeSeasonIdentity() { }

    public static String searchTitle(String title) {
        if (title == null) return "";
        return title.replaceAll("(?i)\\s*[\\[(](?:audio\\s+)?(?:latino|castellano|español|espanol|sub(?:\\s+español)?|doblaje)[^\\])]*[\\])]", "")
                .replaceAll("(?i)\\s*-\\s*(?:audio\\s+)?(?:latino|castellano|español|espanol|sub).*$", "")
                .replaceAll("(?i)\\s+(?:latino|castellano)$", "")
                .replaceAll("\\s+", " ").trim();
    }

    public static String normalize(String title) {
        String clean = Normalizer.normalize(searchTitle(title), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "").toLowerCase(Locale.ROOT);
        clean = clean.replaceAll("\\b(\\d+)(?:st|nd|rd|th)\\s+season\\b", "season $1")
                .replaceAll("\\btemporada\\s*(\\d+)", "season $1")
                .replaceAll("\\bseason\\s*(\\d+)", "season $1")
                .replaceAll("\\b(?:parte|part)\\s*(\\d+)", "part $1");
        return clean.replaceAll("[^a-z0-9]", "");
    }

    public static boolean matches(String requested, String actual) {
        String wanted = normalize(requested);
        return !wanted.isEmpty() && wanted.equals(normalize(actual));
    }
}
