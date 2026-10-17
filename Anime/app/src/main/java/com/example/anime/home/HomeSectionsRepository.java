package com.example.anime.home;

import android.util.Log;
import com.example.anime.activities.GeneroAnimeActivity;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.managers.RecommendationManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.JikanApiClient;
import com.example.anime.utils.LocalJsonCacheManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/** Definiciones, fuentes y cache de las secciones. No conserva vistas del Inicio. */
public final class HomeSectionsRepository {
    static final int HOME_MODULE_ITEMS = 16;
    private static final long GENRE_TTL = 6 * 60 * 60 * 1000L;
    private static final long SEASON_TTL = 2 * 60 * 60 * 1000L;
    private static final MemoryCache SHARED_MEMORY = new MemoryCache();

    public enum Kind { POPULAR, RECOMMENDATIONS, CURRENT_SEASON, SEARCHED_SEASON, AV1_GENRE, V1_GENRE }

    public static final class Section {
        public final Kind kind;
        public final String title;
        public final int accentColor;
        public final String cacheKey;
        public final long ttlMs;
        public final String moduleType;
        public final String genreSlug;

        Section(Kind kind, String title, int accentColor, String cacheKey, long ttlMs,
                String moduleType, String genreSlug) {
            this.kind = kind;
            this.title = title;
            this.accentColor = accentColor;
            this.cacheKey = cacheKey;
            this.ttlMs = ttlMs;
            this.moduleType = moduleType;
            this.genreSlug = genreSlug;
        }

        public boolean hasSeeMore() { return moduleType != null || genreSlug != null; }
    }

    public static List<Section> activeSections() {
        List<Section> sections = new ArrayList<>(Arrays.asList(
                new Section(Kind.POPULAR, "Lo mas popular", 0xFFFF9800, "home:popular",
                        SEASON_TTL, GeneroAnimeActivity.MODULE_POPULAR, null),
                new Section(Kind.RECOMMENDATIONS, "Nuestras recomendaciones", 0xFF00ACC1,
                        "home:recommendations", 45 * 60 * 1000L, GeneroAnimeActivity.MODULE_RECOMMENDATIONS, null),
                new Section(Kind.CURRENT_SEASON, "Animes de Temporada", 0xFF26A69A,
                        "home:season_now", SEASON_TTL, null, null),
                new Section(Kind.SEARCHED_SEASON, "Lo que muchos buscan", 0xFFEF5350,
                        "home:season_spring_2024", SEASON_TTL, null, null)));
        String[][] genres = {{"Romance", "romance"}, {"Acción", "accion"}, {"Aventura", "aventura"},
                {"Comedia", "comedia"}, {"Fantasía", "fantasia"}, {"Drama", "drama"}};
        for (String[] genre : genres) sections.add(genre(Kind.AV1_GENRE, genre[0], genre[1]));
        return sections;
    }

    // Se conserva la configuracion anterior, sin activarla en el Inicio.
    static List<Section> inactiveV1Sections() {
        List<Section> sections = new ArrayList<>();
        String[][] genres = {{"Romance", "3"}, {"Acción", "1"}, {"Aventura", "23"},
                {"Comedia", "5"}, {"Fantasía", "13"}, {"Drama", "6"}};
        for (String[] genre : genres) sections.add(genre(Kind.V1_GENRE, genre[0], genre[1]));
        return sections;
    }

    private static Section genre(Kind kind, String title, String slug) {
        boolean av1 = kind == Kind.AV1_GENRE;
        return new Section(kind, title, av1 ? 0xFF4CAF50 : 0xFFFF4500,
                (av1 ? "animeav1:" : "animev1:") + slug, GENRE_TTL, null, slug);
    }

    interface Sources {
        List<AnimeItem> recommendations() throws Exception;
        List<AnimeItem> popular() throws Exception;
        List<AnimeItem> currentSeason() throws Exception;
        List<AnimeItem> searchedSeason() throws Exception;
        List<AnimeItem> genre(boolean av1, String slug) throws Exception;
    }

    interface DiskCache {
        Entry read(String key);
        void write(String key, List<AnimeItem> items, long ttlMs);
        void clear(String key);
    }

    static final class Entry {
        final List<AnimeItem> items;
        final long savedAt;
        Entry(List<AnimeItem> items, long savedAt) { this.items = items; this.savedAt = savedAt; }
    }

    static final class MemoryCache {
        private final Map<String, Entry> entries = new HashMap<>();
        private final Set<String> diskKeys = new HashSet<>();

        synchronized Entry read(String key) {
            Entry entry = entries.get(key);
            return entry == null ? null : new Entry(copyItems(entry.items), entry.savedAt);
        }
        synchronized void put(String key, List<AnimeItem> items, long savedAt) {
            entries.put(key, new Entry(copyItems(items), savedAt));
        }
        synchronized void track(String key) { diskKeys.add(key); }
        synchronized Set<String> clear() {
            Set<String> keys = new HashSet<>(diskKeys);
            entries.clear();
            diskKeys.clear();
            return keys;
        }
    }

    public static final class CachedResult {
        public final List<AnimeItem> items;
        public final boolean fresh;
        CachedResult(List<AnimeItem> items, boolean fresh) { this.items = items; this.fresh = fresh; }
    }

    private final DiskCache disk;
    private final MemoryCache memory;
    private final Sources sources;
    private final LongSupplier clock;

    public HomeSectionsRepository(LocalJsonCacheManager cache, RecommendationManager recommendations,
            AnimeSourceResolver resolver) {
        this(new DiskCache() {
            @Override public Entry read(String key) {
                LocalJsonCacheManager.CacheEntry entry = cache.getEntry(LocalJsonCacheManager.homeGenreKey(key));
                return entry == null ? null : new Entry(cache.parseAnimeItemList(entry), entry.savedAtMs);
            }
            @Override public void write(String key, List<AnimeItem> items, long ttlMs) {
                cache.putAnimeItemList(LocalJsonCacheManager.homeGenreKey(key), items, ttlMs);
            }
            @Override public void clear(String key) {
                cache.invalidate(LocalJsonCacheManager.homeGenreKey(key));
            }
        }, SHARED_MEMORY, new LiveSources(recommendations, resolver), System::currentTimeMillis);
    }

    HomeSectionsRepository(DiskCache disk, MemoryCache memory, Sources sources, LongSupplier clock) {
        this.disk = disk;
        this.memory = memory;
        this.sources = sources;
        this.clock = clock;
    }

    public CachedResult readCache(Section section, boolean forceRefresh, boolean allowStale) {
        if (forceRefresh) return null;
        Entry cached = memory.read(section.cacheKey);
        if (cached != null) {
            boolean fresh = isFresh(cached.savedAt, section.ttlMs);
            if (fresh || allowStale) return new CachedResult(cached.items, fresh);
        }
        memory.track(section.cacheKey);
        Entry stored = disk.read(section.cacheKey);
        if (stored == null || stored.items == null || stored.items.isEmpty()) return null;
        memory.put(section.cacheKey, stored.items, stored.savedAt > 0L ? stored.savedAt : clock.getAsLong());
        boolean fresh = isFresh(stored.savedAt, section.ttlMs);
        return fresh || allowStale ? new CachedResult(copyItems(stored.items), fresh) : null;
    }

    public List<AnimeItem> fetchFresh(Section section) throws Exception {
        List<AnimeItem> items;
        switch (section.kind) {
            case POPULAR: items = sources.popular(); break;
            case RECOMMENDATIONS: items = sources.recommendations(); break;
            case CURRENT_SEASON: items = sources.currentSeason(); break;
            case SEARCHED_SEASON: items = sources.searchedSeason(); break;
            case AV1_GENRE:
            case V1_GENRE:
                boolean av1 = section.kind == Kind.AV1_GENRE;
                items = sources.genre(av1, section.genreSlug);
                for (AnimeItem item : items) {
                    item.setFuente(av1 ? "animeav1" : "animev1");
                    if (av1) item.setDublado(false);
                }
                return items;
            default: throw new IllegalArgumentException("Seccion desconocida");
        }
        return normalizeItems(items);
    }

    public void saveFresh(Section section, List<AnimeItem> items) {
        List<AnimeItem> safeItems = copyItems(items);
        memory.put(section.cacheKey, safeItems, clock.getAsLong());
        disk.write(section.cacheKey, safeItems, section.ttlMs);
        memory.track(section.cacheKey);
    }

    public void clearCache() {
        for (String key : memory.clear()) disk.clear(key);
    }

    private boolean isFresh(long savedAt, long ttlMs) {
        return savedAt > 0L && clock.getAsLong() - savedAt <= ttlMs;
    }

    static List<AnimeItem> normalizeItems(List<AnimeItem> source) {
        List<AnimeItem> normalized = new ArrayList<>();
        if (source == null || source.isEmpty()) return normalized;

        Set<String> seen = new LinkedHashSet<>();
        for (AnimeItem item : source) {
            if (item == null || item.getTitulo() == null || item.getDetailUrl() == null) continue;
            String key = item.getDetailUrl().trim().toLowerCase();
            if (key.isEmpty() || seen.contains(key)) continue;
            seen.add(key);

            AnimeItem clean = copyItem(item);
            clean.setAnime(true);
            if (clean.getFuente() == null || clean.getFuente().trim().isEmpty()) {
                clean.setFuente("animeav1");
            }
            normalized.add(clean);
            if (normalized.size() >= HOME_MODULE_ITEMS) break;
        }
        return normalized;
    }

    private static void appendUniqueItems(List<AnimeItem> target, List<AnimeItem> source, int limit) {
        if (target == null || source == null || target.size() >= limit) return;
        Set<String> seen = new HashSet<>();
        for (AnimeItem item : target) {
            if (item != null && item.getDetailUrl() != null) {
                seen.add(item.getDetailUrl().trim().toLowerCase());
            }
        }
        for (AnimeItem item : source) {
            if (target.size() >= limit) break;
            if (item == null || item.getDetailUrl() == null) continue;
            String key = item.getDetailUrl().trim().toLowerCase();
            if (key.isEmpty() || seen.contains(key)) continue;
            seen.add(key);
            target.add(copyItem(item));
        }
    }

    private static AnimeItem copyItem(AnimeItem source) {
        AnimeItem copy = new AnimeItem(
                source.getTitulo(),
                source.getEpisodio(),
                source.getImagenUrl(),
                source.getDetailUrl(),
                source.getDayOfWeek()
        );
        copy.setAnime(source.isAnime());
        copy.setHasLatino(false);
        copy.setDublado(false);
        copy.setFuente(source.getFuente());
        copy.setSinopsis(source.getSinopsis());
        copy.setSeasonUrls(source.getSeasonUrls());
        return copy;
    }

    static List<AnimeItem> copyItems(List<AnimeItem> source) {
        List<AnimeItem> copy = new ArrayList<>();
        if (source == null) return copy;
        for (AnimeItem item : source) {
            if (item == null) continue;
            AnimeItem clone = new AnimeItem(
                    item.getTitulo(),
                    item.getEpisodio(),
                    item.getImagenUrl(),
                    item.getDetailUrl(),
                    item.getDayOfWeek()
            );
            clone.setAnime(item.isAnime());
            clone.setHasLatino(false);
            clone.setDublado(false);
            clone.setFuente(item.getFuente());
            clone.setSinopsis(item.getSinopsis());
            clone.setSeasonUrls(item.getSeasonUrls());
            copy.add(clone);
        }
        return copy;
    }

    private static final class LiveSources implements Sources {
        private final RecommendationManager recommendationManager;
        private final AnimeSourceResolver animeSourceResolver;

        LiveSources(RecommendationManager recommendations, AnimeSourceResolver resolver) {
            this.recommendationManager = recommendations;
            this.animeSourceResolver = resolver;
        }
        @Override public List<AnimeItem> recommendations() {
            return recommendationManager != null
                    ? recommendationManager.getPersonalizedRecommendations(HOME_MODULE_ITEMS) : new ArrayList<>();
        }
        @Override public List<AnimeItem> popular() throws Exception {
            List<AnimeItem> resolved = new ArrayList<>();

            try {
                List<String> topTitles = JikanApiClient.fetchTopAnimeTitles(24);
                if (animeSourceResolver != null) {
                    resolved.addAll(animeSourceResolver.resolvePreferAnimeAV1(topTitles, HOME_MODULE_ITEMS));
                }
            } catch (Exception e) {
                Log.w("HomeFragment", "Popular module Jikan fetch failed, using AV1 fallback", e);
            }

            if (resolved.size() < HOME_MODULE_ITEMS) {
                List<AnimeItem> av1Fallback = AnimeAV1Scraper.fetchByGenre("accion", 1, HOME_MODULE_ITEMS);
                for (AnimeItem item : av1Fallback) {
                    if (item == null) continue;
                    item.setAnime(true);
                    item.setFuente("animeav1");
                    item.setDublado(false);
                }
                appendUniqueItems(resolved, av1Fallback, HOME_MODULE_ITEMS);
            }
            return resolved;
        }
        @Override public List<AnimeItem> currentSeason() throws Exception {
            return resolveJikanSeasonTitles(JikanApiClient.fetchCurrentSeasonAnimeTitles(16), "romance");
        }
        @Override public List<AnimeItem> searchedSeason() throws Exception {
            return resolveJikanSeasonTitles(JikanApiClient.fetchSeasonAnimeTitles(2024, "spring", 16), "accion");
        }
        @Override public List<AnimeItem> genre(boolean av1, String slug) throws Exception {
            return av1 ? AnimeAV1Scraper.fetchByGenre(slug, 1, 16)
                    : AnimeV1Scraper.fetchByGenreSlug(slug, 1, 16);
        }

        private List<AnimeItem> resolveJikanSeasonTitles(List<String> titles, String fallbackGenreSlug) throws Exception {
            List<AnimeItem> resolved = new ArrayList<>();
            try {
                if (animeSourceResolver != null) {
                    resolved.addAll(animeSourceResolver.resolvePreferAnimeAV1(titles, HOME_MODULE_ITEMS));
                }
            } catch (Exception e) {
                Log.w("HomeFragment", "Season module resolve failed, using AV1 fallback", e);
            }

            if (resolved.size() < HOME_MODULE_ITEMS) {
                List<AnimeItem> fallback = AnimeAV1Scraper.fetchByGenre(fallbackGenreSlug, 1, HOME_MODULE_ITEMS);
                for (AnimeItem item : fallback) {
                    if (item == null) continue;
                    item.setAnime(true);
                    item.setFuente("animeav1");
                    item.setDublado(false);
                }
                appendUniqueItems(resolved, fallback, HOME_MODULE_ITEMS);
            }
            return resolved;
        }
    }
}
