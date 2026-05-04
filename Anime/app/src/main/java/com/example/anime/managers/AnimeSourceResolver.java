package com.example.anime.managers;

import androidx.annotation.Nullable;

import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.utils.SearchFuzzyMatcher;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Resuelve animes por titulo priorizando AnimeAV1 y usando JKAnime como fallback.
 */
public class AnimeSourceResolver {

    private static final int SOURCE_SEARCH_RESULT_LIMIT = 8;
    private final Map<String, AnimeItem> queryCache = new HashMap<>();

    public List<AnimeItem> resolvePreferAnimeAV1(List<String> titles, int limit) {
        List<AnimeItem> resolved = new ArrayList<>();
        if (titles == null || titles.isEmpty() || limit <= 0) return resolved;

        Set<String> seen = new HashSet<>();

        for (String title : titles) {
            if (resolved.size() >= limit) break;
            AnimeItem item = resolvePreferAnimeAV1(title);
            if (item == null) continue;

            String dedupe = dedupeKey(item);
            if (dedupe.isEmpty() || seen.contains(dedupe)) continue;

            seen.add(dedupe);
            resolved.add(item);
        }

        return resolved;
    }

    @Nullable
    public AnimeItem resolvePreferAnimeAV1(String title) {
        String query = title != null ? title.trim() : "";
        if (query.isEmpty()) return null;

        String cacheKey = normalize(query);
        if (queryCache.containsKey(cacheKey)) {
            return cloneItem(queryCache.get(cacheKey));
        }

        AnimeItem fromAv1 = findBestMatch(query, searchSafelyAv1(query), "animeav1");
        if (fromAv1 != null) {
            queryCache.put(cacheKey, cloneItem(fromAv1));
            return fromAv1;
        }

        AnimeItem fromJk = findBestMatch(query, searchSafelyJk(query), "jkanime");
        if (fromJk != null) {
            queryCache.put(cacheKey, cloneItem(fromJk));
            return fromJk;
        }

        queryCache.put(cacheKey, null);
        return null;
    }

    private List<AnimeItem> searchSafelyAv1(String query) {
        try {
            List<AnimeItem> list = AnimeAV1Scraper.searchAnime(query);
            if (list == null) return Collections.emptyList();
            return list.subList(0, Math.min(SOURCE_SEARCH_RESULT_LIMIT, list.size()));
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    private List<AnimeItem> searchSafelyJk(String query) {
        try {
            List<AnimeItem> list = JKAnimeScraper.searchAnime(query);
            if (list == null) return Collections.emptyList();
            return list.subList(0, Math.min(SOURCE_SEARCH_RESULT_LIMIT, list.size()));
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    @Nullable
    private AnimeItem findBestMatch(String query, List<AnimeItem> options, String source) {
        if (options == null || options.isEmpty()) return null;

        String normalizedQuery = normalize(query);
        AnimeItem best = null;
        float bestScore = -1f;

        for (AnimeItem candidate : options) {
            if (candidate == null || candidate.getTitulo() == null) continue;
            String normalizedTitle = normalize(candidate.getTitulo());
            if (normalizedTitle.isEmpty()) continue;

            float score = score(normalizedQuery, normalizedTitle);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }

        if (best == null) return null;

        AnimeItem picked = cloneItem(best);
        picked.setAnime(true);
        picked.setFuente(source);
        picked.setDublado("animeav1".equals(source));
        return picked;
    }

    private float score(String query, String title) {
        if (query.equals(title)) return 1000f;
        if (title.startsWith(query)) return 900f;
        if (title.contains(query)) return 800f;

        float similarity = SearchFuzzyMatcher.getSimilarity(query, title);
        if (query.length() > 5 && title.length() > 5 && title.contains(query.substring(0, 5))) {
            similarity += 10f;
        }
        return similarity;
    }

    private String dedupeKey(AnimeItem item) {
        if (item == null) return "";
        if (item.getDetailUrl() != null && !item.getDetailUrl().trim().isEmpty()) {
            return item.getDetailUrl().trim().toLowerCase(Locale.ROOT);
        }
        return normalize(item.getTitulo());
    }

    private String normalize(String value) {
        if (value == null) return "";
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    @Nullable
    private AnimeItem cloneItem(@Nullable AnimeItem source) {
        if (source == null) return null;
        AnimeItem copy = new AnimeItem(
                source.getTitulo(),
                source.getEpisodio(),
                source.getImagenUrl(),
                source.getDetailUrl(),
                source.getDayOfWeek()
        );
        copy.setAnime(source.isAnime());
        copy.setHasLatino(source.isHasLatino());
        copy.setDublado(source.isDublado());
        copy.setFuente(source.getFuente());
        copy.setSinopsis(source.getSinopsis());
        copy.setSeasonUrls(source.getSeasonUrls());
        return copy;
    }
}
