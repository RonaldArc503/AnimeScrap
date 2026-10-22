package com.example.anime.calendar;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.AnimeSchedule;
import com.example.anime.utils.CanonicalAnimeUtil;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;

/** Exact normalized aliases only: a short series prefix must never select another season. */
public final class ScheduleCatalogMatcher {
    private ScheduleCatalogMatcher() { }

    public static boolean matchesTitle(AnimeSchedule schedule, String candidate) {
        String normalized = normalize(candidate);
        if (normalized.isEmpty()) return false;
        if (normalized.equals(normalize(schedule.title))) return true;
        if (schedule.titles != null) for (String title : schedule.titles) {
            if (normalized.equals(normalize(title))) return true;
        }
        return false;
    }

    public static AnimeItem find(AnimeSchedule schedule, List<AnimeItem> candidates) {
        AnimeItem best = null;
        int bestScore = -1;
        boolean ambiguous = false;
        for (AnimeItem candidate : candidates) {
            if (candidate == null || !isProviderUrl(candidate.getDetailUrl()) || !matchesTitle(schedule, candidate.getTitulo())) continue;
            String url = candidate.getDetailUrl().toLowerCase(Locale.ROOT);
            int score = url.contains("animeav1.com/") ? 30 : url.contains("jkanime.net/") ? 20 : 10;
            if (CanonicalAnimeUtil.hasExplicitLatinoAudioTag(candidate.getTitulo()) || candidate.isHasLatino()) score -= 1;
            if (score > bestScore) { best = candidate; bestScore = score; ambiguous = false; }
            else if (score == bestScore && best != null && !com.example.anime.WatchedManager.getAnimeBaseUrl(best.getDetailUrl())
                    .equalsIgnoreCase(com.example.anime.WatchedManager.getAnimeBaseUrl(candidate.getDetailUrl()))) ambiguous = true;
        }
        return ambiguous ? null : best;
    }

    /** Prepared off the UI thread once per favorites/schedule change, rather than scanning per card bind. */
    public static Set<Integer> favoriteIds(Iterable<List<AnimeSchedule>> days, List<AnimeItem> favorites) {
        return favoriteIds(days, favorites, java.util.Collections.emptyMap());
    }

    public static Set<Integer> favoriteIds(Iterable<List<AnimeSchedule>> days, List<AnimeItem> favorites,
                                           Map<Integer, AnimeItem> verifiedLinks) {
        Set<String> titles = new HashSet<>();
        Set<String> urls = new HashSet<>();
        for (AnimeItem favorite : favorites) {
            if (favorite != null && isProviderUrl(favorite.getDetailUrl())) {
                String title = normalize(favorite.getTitulo());
                if (!title.isEmpty()) titles.add(title);
                urls.add(com.example.anime.WatchedManager.getAnimeBaseUrl(favorite.getDetailUrl()).toLowerCase(Locale.ROOT));
            }
        }
        Set<Integer> result = new HashSet<>();
        for (List<AnimeSchedule> day : days) {
            if (day == null) continue;
            for (AnimeSchedule item : day) {
                if (item == null || item.anilistId <= 0 || result.contains(item.anilistId)) continue;
                AnimeItem verified = verifiedLinks.get(item.anilistId);
                if (verified != null && (titles.contains(normalize(verified.getTitulo()))
                        || urls.contains(com.example.anime.WatchedManager.getAnimeBaseUrl(verified.getDetailUrl()).toLowerCase(Locale.ROOT)))) {
                    result.add(item.anilistId); continue;
                }
                if (titles.contains(normalize(item.title))) { result.add(item.anilistId); continue; }
                if (item.titles != null) for (String alias : item.titles) {
                    if (titles.contains(normalize(alias))) { result.add(item.anilistId); break; }
                }
            }
        }
        return result;
    }

    public static boolean isProviderUrl(String url) {
        if (url == null) return false;
        try {
            java.net.URI uri = java.net.URI.create(url);
            String host = uri.getHost();
            return "https".equalsIgnoreCase(uri.getScheme()) && host != null
                    && (host.equalsIgnoreCase("animeav1.com") || host.equalsIgnoreCase("jkanime.net"));
        } catch (IllegalArgumentException invalid) { return false; }
    }

    static String normalize(String title) {
        String clean = CanonicalAnimeUtil.normalizeAnimeTitle(title).toLowerCase(Locale.ROOT);
        clean = Normalizer.normalize(clean, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        clean = clean.replaceAll("(\\d+)(?:st|nd|rd|th)\\s+season", "season $1")
                .replaceAll("(?:season|temporada)\\s*(\\d+)", "s$1")
                .replaceAll("(?:part|parte)\\s*(\\d+)", "p$1");
        return clean.replaceAll("[^\\p{L}\\p{N}]", "");
    }
}
