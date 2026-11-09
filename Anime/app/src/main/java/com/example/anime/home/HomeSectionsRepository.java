package com.example.anime.home;

import com.example.anime.activities.GeneroAnimeActivity;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.managers.RecommendationManager;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.AnimeV1Scraper;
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

    public enum Kind { POPULAR, DUBBED, RECOMMENDATIONS, CURRENT_SEASON, SEARCHED_SEASON, AV1_CATEGORY, AV1_GENRE, V1_GENRE }

    public static final class Section {
        public final Kind kind;
        public final String title;
        public final int accentColor;
        public final String cacheKey;
        public final long ttlMs;
        public final String moduleType;
        public final String genreSlug;
        public final String categorySlug;

        Section(Kind kind, String title, int accentColor, String cacheKey, long ttlMs,
                String moduleType, String genreSlug, String categorySlug) {
            this.kind = kind;
            this.title = title;
            this.accentColor = accentColor;
            this.cacheKey = cacheKey;
            this.ttlMs = ttlMs;
            this.moduleType = moduleType;
            this.genreSlug = genreSlug;
            this.categorySlug = categorySlug;
        }

        public boolean hasSeeMore() { return moduleType != null || genreSlug != null || categorySlug != null; }
    }

    public static List<Section> activeSections() {
        List<Section> sections = new ArrayList<>(Arrays.asList(
                new Section(Kind.POPULAR, "Lo mas popular", 0xFFFF9800, "home:popular",
                        SEASON_TTL, GeneroAnimeActivity.MODULE_POPULAR, null, null),
                new Section(Kind.DUBBED, "Doblajes", 0xFFAB87FF, "home:dubbed_v1",
                        DubbedCatalogRepository.MIN_REFRESH_MS, GeneroAnimeActivity.MODULE_DUBBED, null, null),
                new Section(Kind.RECOMMENDATIONS, "Nuestras recomendaciones", 0xFF00ACC1,
                        "home:recommendations", 45 * 60 * 1000L, GeneroAnimeActivity.MODULE_RECOMMENDATIONS, null, null),
                new Section(Kind.CURRENT_SEASON, "Animes de Temporada", 0xFF26A69A,
                        "home:season_now", SEASON_TTL, null, null, null),
                category("Películas", "pelicula"),
                category("Especiales", "especial"),
                category("ONAs", "ona"),
                new Section(Kind.SEARCHED_SEASON, "Lo que muchos buscan", 0xFFEF5350,
                        "home:season_spring_2024", SEASON_TTL, null, null, null)));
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
                (av1 ? "animeav1:" : "animev1:") + slug, GENRE_TTL, null, slug, null);
    }

    private static Section category(String title, String slug) {
        return new Section(Kind.AV1_CATEGORY, title, 0xFF4CAF50,
                "animeav1:category:" + slug, GENRE_TTL, null, null, slug);
    }

    interface Sources {
        default List<AnimeItem> dubbed(boolean forceRefresh) throws Exception { return new ArrayList<>(); }
        List<AnimeItem> recommendations() throws Exception;
        List<AnimeItem> popular() throws Exception;
        List<AnimeItem> currentSeason() throws Exception;
        List<AnimeItem> searchedSeason() throws Exception;
        List<AnimeItem> genre(boolean av1, String slug) throws Exception;
        List<AnimeItem> category(String slug) throws Exception;
        default Result discovery(Kind kind, boolean forceRefresh) throws Exception {
            switch (kind) {
                case POPULAR: return new Result(popular(), "");
                case CURRENT_SEASON: return new Result(currentSeason(), "");
                case SEARCHED_SEASON: return new Result(searchedSeason(), "");
                default: throw new IllegalArgumentException("No es un modulo de descubrimiento");
            }
        }
        default void clearDiscoveryCache() { }
        default Result discovery(Kind kind, boolean force, java.util.function.Consumer<Result> partial) throws Exception {
            return discovery(kind, force);
        }
    }

    interface DiskCache {
        Entry read(String key);
        void write(String key, List<AnimeItem> items, long ttlMs);
        void clear(String key);
        default void writeNotice(String key, String notice, long ttlMs) { }
    }

    static final class Entry {
        final List<AnimeItem> items;
        final long savedAt;
        final String notice;
        Entry(List<AnimeItem> items, long savedAt) { this(items, savedAt, ""); }
        Entry(List<AnimeItem> items, long savedAt, String notice) {
            this.items = items; this.savedAt = savedAt; this.notice = notice;
        }
    }

    static final class MemoryCache {
        private final Map<String, Entry> entries = new HashMap<>();
        private final Set<String> diskKeys = new HashSet<>();

        synchronized Entry read(String key) {
            Entry entry = entries.get(key);
            return entry == null ? null : new Entry(copyItems(entry.items), entry.savedAt, entry.notice);
        }
        synchronized void put(String key, List<AnimeItem> items, long savedAt) {
            put(key, items, savedAt, "");
        }
        synchronized void put(String key, List<AnimeItem> items, long savedAt, String notice) {
            entries.put(key, new Entry(copyItems(items), savedAt, notice));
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
        public final String notice;
        CachedResult(List<AnimeItem> items, boolean fresh, String notice) {
            this.items = items; this.fresh = fresh; this.notice = notice;
        }
    }

    public static final class Result {
        public final List<AnimeItem> items;
        public final String notice;
        Result(List<AnimeItem> items, String notice) { this.items = items; this.notice = notice; }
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
                return entry == null ? null : new Entry(cache.parseAnimeItemList(entry), entry.savedAtMs,
                        cache.parse(cache.getEntry(LocalJsonCacheManager.homeGenreKey(key) + ":notice"), String.class));
            }
            @Override public void write(String key, List<AnimeItem> items, long ttlMs) {
                cache.putAnimeItemList(LocalJsonCacheManager.homeGenreKey(key), items, ttlMs);
            }
            @Override public void clear(String key) {
                cache.invalidate(LocalJsonCacheManager.homeGenreKey(key));
                cache.invalidate(LocalJsonCacheManager.homeGenreKey(key) + ":notice");
            }
            @Override public void writeNotice(String key, String notice, long ttlMs) {
                cache.put(LocalJsonCacheManager.homeGenreKey(key) + ":notice", notice == null ? "" : notice, ttlMs);
            }
        }, SHARED_MEMORY, new LiveSources(cache, recommendations, resolver), System::currentTimeMillis);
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
            boolean fresh = isFresh(cached.savedAt, section.ttlMs) && !needsDiscoveryRefresh(section, cached.notice);
            if (fresh || allowStale) return new CachedResult(cached.items, fresh, cached.notice);
        }
        memory.track(section.cacheKey);
        Entry stored = disk.read(section.cacheKey);
        if (stored == null || stored.items == null || stored.items.isEmpty()) return null;
        memory.put(section.cacheKey, stored.items, stored.savedAt > 0L ? stored.savedAt : clock.getAsLong(), stored.notice);
        boolean fresh = isFresh(stored.savedAt, section.ttlMs) && !needsDiscoveryRefresh(section, stored.notice);
        return fresh || allowStale ? new CachedResult(copyItems(stored.items), fresh, stored.notice) : null;
    }

    private static boolean needsDiscoveryRefresh(Section section, String notice) {
        return (notice == null || notice.contains("Jikan")) && (section.kind == Kind.POPULAR || section.kind == Kind.CURRENT_SEASON
                || section.kind == Kind.SEARCHED_SEASON);
    }

    public List<AnimeItem> fetchFresh(Section section) throws Exception {
        return fetchResult(section, false).items;
    }

    public Result fetchResult(Section section, boolean forceRefresh) throws Exception {
        return fetchResult(section, forceRefresh, result -> { });
    }

    public Result fetchResult(Section section, boolean forceRefresh,
            java.util.function.Consumer<Result> partial) throws Exception {
        if (section.kind == Kind.POPULAR || section.kind == Kind.CURRENT_SEASON || section.kind == Kind.SEARCHED_SEASON) {
            Result result = sources.discovery(section.kind, forceRefresh,
                    value -> partial.accept(new Result(normalizeItems(value.items), value.notice)));
            return new Result(normalizeItems(result.items), result.notice);
        }
        List<AnimeItem> items;
        switch (section.kind) {
            case DUBBED: items = sources.dubbed(forceRefresh); break;
            case RECOMMENDATIONS: items = sources.recommendations(); break;
            case AV1_CATEGORY: items = sources.category(section.categorySlug); break;
            case AV1_GENRE:
            case V1_GENRE:
                boolean av1 = section.kind == Kind.AV1_GENRE;
                items = sources.genre(av1, section.genreSlug);
                for (AnimeItem item : items) {
                    item.setFuente(av1 ? "animeav1" : "animev1");
                    if (av1) item.setDublado(false);
                }
                return new Result(items, "");
            default: throw new IllegalArgumentException("Seccion desconocida");
        }
        return new Result(normalizeItems(items), "");
    }

    public void saveFresh(Section section, List<AnimeItem> items) {
        saveFresh(section, new Result(items, ""));
    }

    public void saveFresh(Section section, Result result) {
        List<AnimeItem> safeItems = copyItems(result.items);
        if (safeItems.isEmpty()) {
            CachedResult cached = readCache(section, false, true);
            if (cached != null && !cached.items.isEmpty()) return;
        }
        memory.put(section.cacheKey, safeItems, clock.getAsLong(), result.notice);
        disk.write(section.cacheKey, safeItems, section.ttlMs);
        disk.writeNotice(section.cacheKey, result.notice, section.ttlMs);
        memory.track(section.cacheKey);
    }

    public void clearCache() {
        for (String key : memory.clear()) disk.clear(key);
        sources.clearDiscoveryCache();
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

    private static AnimeItem copyItem(AnimeItem source) {
        AnimeItem copy = new AnimeItem(
                source.getTitulo(),
                source.getEpisodio(),
                source.getImagenUrl(),
                source.getDetailUrl(),
                source.getDayOfWeek()
        );
        copy.setAnime(source.isAnime());
        copy.setHasLatino(source.isHasLatino() && "firebase:catalogo_audio".equals(source.getCatalogMetadataSource()));
        copy.setCatalogMetadataSource(source.getCatalogMetadataSource());
        copy.setDublado(false);
        copy.setFuente(source.getFuente());
        copy.setSinopsis(source.getSinopsis());
        copy.setSeasonUrls(source.getSeasonUrls() == null ? new ArrayList<>() : new ArrayList<>(source.getSeasonUrls()));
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
            clone.setHasLatino(item.isHasLatino() && "firebase:catalogo_audio".equals(item.getCatalogMetadataSource()));
            clone.setCatalogMetadataSource(item.getCatalogMetadataSource());
            clone.setDublado(false);
            clone.setFuente(item.getFuente());
            clone.setSinopsis(item.getSinopsis());
            clone.setSeasonUrls(item.getSeasonUrls() == null ? new ArrayList<>() : new ArrayList<>(item.getSeasonUrls()));
            copy.add(clone);
        }
        return copy;
    }

    private static final class LiveSources implements Sources {
        private final RecommendationManager recommendationManager;
        private final HomeDiscoveryRepository discovery;
        private final DubbedCatalogRepository dubbed;

        LiveSources(LocalJsonCacheManager cache, RecommendationManager recommendations, AnimeSourceResolver resolver) {
            this.recommendationManager = recommendations;
            this.discovery = new HomeDiscoveryRepository(cache, resolver);
            this.dubbed = DubbedCatalogRepository.getInstance(cache);
        }
        @Override public List<AnimeItem> dubbed(boolean forceRefresh) throws Exception {
            DubbedCatalogRepository.Page page = dubbed.loadPage("", forceRefresh);
            if (page.stale) throw new java.io.IOException("No se pudo actualizar Doblajes");
            return page.items;
        }
        @Override public List<AnimeItem> recommendations() {
            return recommendationManager != null
                    ? recommendationManager.getPersonalizedRecommendations(HOME_MODULE_ITEMS) : new ArrayList<>();
        }
        @Override public List<AnimeItem> popular() throws Exception { return discovery(Kind.POPULAR, false).items; }
        @Override public List<AnimeItem> currentSeason() throws Exception { return discovery(Kind.CURRENT_SEASON, false).items; }
        @Override public List<AnimeItem> searchedSeason() throws Exception { return discovery(Kind.SEARCHED_SEASON, false).items; }
        @Override public Result discovery(Kind kind, boolean forceRefresh) throws Exception {
            return discovery(kind, forceRefresh, result -> { });
        }
        @Override public Result discovery(Kind kind, boolean forceRefresh,
                java.util.function.Consumer<Result> partial) throws Exception {
            java.util.function.Consumer<HomeDiscoveryRepository.Page> onPage =
                    page -> partial.accept(new Result(page.items, page.notice));
            HomeDiscoveryRepository.Page page;
            switch (kind) {
                case POPULAR:
                    page = discovery.loadPopularPage(1, HomeDiscoveryRepository.Provider.AUTO, forceRefresh, onPage);
                    break;
                case CURRENT_SEASON: page = discovery.loadCurrentSeason(forceRefresh, onPage); break;
                case SEARCHED_SEASON: page = discovery.loadSearchedSeason(forceRefresh, onPage); break;
                default: throw new IllegalArgumentException("Modulo desconocido");
            }
            return new Result(page.items, page.notice);
        }
        @Override public void clearDiscoveryCache() { discovery.clearCache(); }
        @Override public List<AnimeItem> genre(boolean av1, String slug) throws Exception {
            return av1 ? AnimeAV1Scraper.fetchByGenre(slug, 1, 16)
                    : AnimeV1Scraper.fetchByGenreSlug(slug, 1, 16);
        }
        @Override public List<AnimeItem> category(String slug) throws Exception {
            return AnimeAV1Scraper.fetchByCategory(slug, 1, HOME_MODULE_ITEMS);
        }
    }
}
