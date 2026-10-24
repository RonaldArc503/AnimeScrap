package com.example.anime.manga.models;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/** Conservative title matching: a partial match must always be chosen by the user. */
public final class AnimeMangaMatcher {
    private AnimeMangaMatcher() {}

    public static String searchTitle(String animeTitle) {
        String title = stripAudio(animeTitle);
        // Only explicit season labels; bare numbers, roman numerals and subtitles may be
        // part of the work's actual name (for example, Lupin III).
        title = title.replaceFirst("(?iu)(?:\\s+|\\s*[-:–—]\\s*|\\s*[\\[(]\\s*)(?:(?:season|temporada)\\s+\\d+|\\d+(?:st|nd|rd|th)\\s+season|s\\d+)\\s*[\\])]?\\s*$", "");
        return title.trim();
    }

    public static String normalize(String title) {
        return Normalizer.normalize(stripAudio(title), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{Nd}]+", " ")
                .trim().replaceAll("\\s+", " ");
    }

    private static String stripAudio(String title) {
        if (title == null) return "";
        return title.trim().replaceFirst("(?iu)(?:\\s+|\\s*[-:–—]\\s*|\\s*[\\[(]\\s*)(?:latino|doblado(?:\\s+al\\s+español)?|castellano|sub(?:titulado)?\\s+español|español\\s+latino)\\s*[\\])]?\\s*$", "").trim();
    }

    public static MangaItem findUnambiguousMatch(String animeTitle, List<MangaItem> results) {
        String full = normalize(animeTitle);
        String base = normalize(searchTitle(animeTitle));
        if (full.isEmpty() || base.isEmpty() || results == null) return null;
        MangaItem match = null;
        for (MangaItem item : results) {
            if (item == null || item.getId() == null || item.getId().trim().isEmpty()) continue;
            String candidate = normalize(item.getTitle());
            if (!candidate.equals(full) && !candidate.equals(base)) continue;
            if (match != null && !match.getId().equals(item.getId())) return null;
            match = item;
        }
        return match;
    }
}
