package com.example.anime.managers;

import android.content.Context;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.WatchProgress;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.JKAnimeScraper;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Recomendador para Home basado en historial y preferencias de genero/tematica.
 * Prioriza AnimeAV1 y usa JKAnime como fallback cuando no hay resultados.
 */
public class RecommendationManager {

    private static final int HISTORY_SAMPLE_SIZE = 20;

    private static final List<String> FALLBACK_GENRES = Arrays.asList(
            "accion", "aventura", "fantasia", "romance", "comedia", "sobrenatural", "drama", "misterio"
    );

    private static final Map<String, List<String>> GENRE_KEYWORDS = buildGenreKeywords();

    private final WatchProgressManager watchProgressManager;
    private final Random random;

    public RecommendationManager(Context context) {
        this.watchProgressManager = new WatchProgressManager(context);
        this.random = new Random();
    }

    public List<AnimeItem> getPersonalizedRecommendations(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 30));

        List<WatchProgress> history = watchProgressManager.getRecentWatching(HISTORY_SAMPLE_SIZE);
        Map<String, Double> genreScores = buildGenreScores(history);
        List<String> rankedGenres = rankGenres(genreScores);
        Set<String> watchedTitles = collectWatchedTitles(history);

        List<AnimeItem> recommendations = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (String genre : rankedGenres) {
            if (recommendations.size() >= safeLimit) break;

            int beforeCount = recommendations.size();
            List<AnimeItem> av1Items = fetchByGenreAv1(genre);
            addCandidates(recommendations, seen, watchedTitles, av1Items, "animeav1", safeLimit);

            boolean noNewFromAv1 = recommendations.size() == beforeCount;
            if (noNewFromAv1) {
                List<AnimeItem> jkItems = fetchByGenreJk(genre);
                addCandidates(recommendations, seen, watchedTitles, jkItems, "jkanime", safeLimit);
            }
        }

        if (recommendations.size() < safeLimit) {
            List<AnimeItem> filler = fetchByGenreAv1("accion");
            addCandidates(recommendations, seen, watchedTitles, filler, "animeav1", safeLimit);
        }

        return recommendations;
    }

    /**
     * Backward-compatible overload.
     */
    public List<AnimeItem> getPersonalizedRecommendations(List<AnimeItem> allAnimes, int limit) {
        List<AnimeItem> personalized = getPersonalizedRecommendations(limit);
        if (!personalized.isEmpty()) {
            return personalized;
        }

        List<AnimeItem> fallback = new ArrayList<>(allAnimes != null ? allAnimes : Collections.emptyList());
        Collections.shuffle(fallback, random);
        if (fallback.size() > limit) {
            return new ArrayList<>(fallback.subList(0, limit));
        }
        return fallback;
    }

    private void addCandidates(
            List<AnimeItem> target,
            Set<String> seen,
            Set<String> watchedTitles,
            List<AnimeItem> source,
            String fuente,
            int limit
    ) {
        if (source == null || source.isEmpty() || target.size() >= limit) return;

        List<AnimeItem> shuffled = new ArrayList<>(source);
        Collections.shuffle(shuffled, random);

        for (AnimeItem item : shuffled) {
            if (target.size() >= limit) break;
            if (item == null || item.getTitulo() == null || item.getDetailUrl() == null) continue;

            String normalizedTitle = normalize(item.getTitulo());
            if (normalizedTitle.isEmpty() || watchedTitles.contains(normalizedTitle)) continue;

            String key = !item.getDetailUrl().trim().isEmpty()
                    ? item.getDetailUrl().trim().toLowerCase(Locale.ROOT)
                    : normalizedTitle;
            if (seen.contains(key)) continue;

            AnimeItem resolved = cloneItem(item);
            resolved.setAnime(true);
            resolved.setFuente(fuente);
            resolved.setDublado("animeav1".equals(fuente));

            target.add(resolved);
            seen.add(key);
        }
    }

    private List<AnimeItem> fetchByGenreAv1(String genreSlug) {
        try {
            return AnimeAV1Scraper.fetchByGenre(genreSlug, 1, 18);
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    private List<AnimeItem> fetchByGenreJk(String genreSlug) {
        try {
            return JKAnimeScraper.fetchAnimesByGenre(genreSlug);
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    private Map<String, Double> buildGenreScores(List<WatchProgress> history) {
        Map<String, Double> scores = new HashMap<>();
        int size = history != null ? history.size() : 0;
        if (size == 0) {
            for (String genre : FALLBACK_GENRES) {
                scores.put(genre, 1d);
            }
            return scores;
        }

        for (int i = 0; i < size; i++) {
            WatchProgress item = history.get(i);
            if (item == null) continue;

            double recencyWeight = Math.max(1d, size - i);
            String text = normalize(item.animeTitle + " " + item.url + " " + item.episodeNumber);
            boolean matched = false;

            for (Map.Entry<String, List<String>> entry : GENRE_KEYWORDS.entrySet()) {
                String genre = entry.getKey();
                for (String token : entry.getValue()) {
                    if (text.contains(token)) {
                        scores.put(genre, scores.getOrDefault(genre, 0d) + recencyWeight);
                        matched = true;
                    }
                }
            }

            if (!matched) {
                String fallbackGenre = FALLBACK_GENRES.get(i % FALLBACK_GENRES.size());
                scores.put(fallbackGenre, scores.getOrDefault(fallbackGenre, 0d) + (recencyWeight * 0.35d));
            }
        }

        for (String genre : FALLBACK_GENRES) {
            scores.putIfAbsent(genre, 0.1d);
        }

        return scores;
    }

    private List<String> rankGenres(Map<String, Double> scoreMap) {
        List<Map.Entry<String, Double>> entries = new ArrayList<>(scoreMap.entrySet());
        entries.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));

        LinkedHashSet<String> ranked = new LinkedHashSet<>();
        for (Map.Entry<String, Double> entry : entries) {
            if (entry.getValue() > 0d) {
                ranked.add(entry.getKey());
            }
            if (ranked.size() >= 6) break;
        }

        ranked.addAll(FALLBACK_GENRES);
        return new ArrayList<>(ranked);
    }

    private Set<String> collectWatchedTitles(List<WatchProgress> history) {
        Set<String> watched = new HashSet<>();
        if (history == null) return watched;

        for (WatchProgress item : history) {
            if (item == null || item.animeTitle == null) continue;
            String normalized = normalize(item.animeTitle);
            if (!normalized.isEmpty()) watched.add(normalized);
        }

        return watched;
    }

    private AnimeItem cloneItem(AnimeItem source) {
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

    private static String normalize(String value) {
        if (value == null) return "";
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT);
        return normalized.replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    private static Map<String, List<String>> buildGenreKeywords() {
        Map<String, List<String>> map = new HashMap<>();

        map.put("romance", Arrays.asList("romance", "love", "pareja", "novia", "novio", "school love", "shojo"));
        map.put("accion", Arrays.asList("accion", "battle", "pelea", "lucha", "hero", "shounen", "guerra"));
        map.put("aventura", Arrays.asList("aventura", "journey", "viaje", "quest", "explor", "pirata"));
        map.put("fantasia", Arrays.asList("fantasia", "magic", "magia", "dragon", "rey demonio", "fairy", "isekai"));
        map.put("comedia", Arrays.asList("comedia", "funny", "humor", "parodia", "slice of life"));
        map.put("drama", Arrays.asList("drama", "tragedia", "sentimental", "emocion", "lagrimas"));
        map.put("sobrenatural", Arrays.asList("sobrenatural", "espiritu", "ghost", "demon", "youkai", "cursed"));
        map.put("misterio", Arrays.asList("misterio", "detective", "crime", "thriller", "psicologico", "investigacion"));

        return map;
    }
}
