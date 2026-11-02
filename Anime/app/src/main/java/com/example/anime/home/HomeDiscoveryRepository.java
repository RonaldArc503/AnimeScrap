package com.example.anime.home;

import android.util.Log;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AniListDiscoveryClient;
import com.example.anime.network.KitsuDiscoveryClient;
import com.example.anime.utils.GsonInstance;
import com.example.anime.utils.LocalJsonCacheManager;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** Misma carga y cache para el Inicio y Ver mas, con fuente estable al paginar. */
public final class HomeDiscoveryRepository {
    public static final int POPULAR_PAGE_SIZE = 25;
    public static final int MAX_POPULAR_PAGES = 20;
    private static final long CACHE_TTL_MS = 2 * 60 * 60 * 1000L;

    // JIKAN se conserva para reconocer la cache anterior, sin consultar el servicio retirado.
    public enum Provider { AUTO, JIKAN, ANILIST, KITSU }

    public static final class Page {
        public final List<AnimeItem> items;
        public final Provider provider;
        public final boolean hasMore;
        public final String notice;
        public Page(List<AnimeItem> items, Provider provider, boolean hasMore, String notice) {
            this.items = new ArrayList<>(items);
            this.provider = provider;
            this.hasMore = hasMore;
            this.notice = notice;
        }
    }

    public static final class CachedPage {
        public final Page page;
        public final boolean fresh;
        public CachedPage(Page page, boolean fresh) { this.page = page; this.fresh = fresh; }
    }

    interface Source {
        AniListDiscoveryClient.TitlesPage popular(int page, int limit) throws Exception;
        AniListDiscoveryClient.TitlesPage currentSeason(int limit) throws Exception;
        AniListDiscoveryClient.TitlesPage season(int year, String season, int limit) throws Exception;
    }
    interface Resolver {
        List<AnimeItem> resolve(List<String> titles, int limit) throws Exception;
        default List<AnimeItem> resolve(List<String> titles, int limit,
                java.util.function.Consumer<List<AnimeItem>> partial) throws Exception { return resolve(titles, limit); }
    }
    interface Store {
        CachedPage read(String key);
        void write(String key, Page page);
        default CachedPage legacyPopular() { return null; }
        default void clear() { }
    }

    private final Store store;
    private final Source kitsu, anilist;
    private final Resolver resolver;
    private final BiConsumer<String, Exception> onFailure;

    public HomeDiscoveryRepository(LocalJsonCacheManager cache, AnimeSourceResolver resolver) {
        this(new LocalStore(cache), kitsuSource(), anilistSource(), new Resolver() {
            public List<AnimeItem> resolve(List<String> titles, int limit) {
                return resolver.resolvePreferAnimeAV1(titles, limit);
            }
            public List<AnimeItem> resolve(List<String> titles, int limit,
                    java.util.function.Consumer<List<AnimeItem>> partial) {
                return resolver.resolvePreferAnimeAV1(titles, limit, partial);
            }
        },
                (name, error) -> Log.w("HomeDiscovery", name + " no disponible", error));
    }

    HomeDiscoveryRepository(Store store, Source kitsu, Source anilist, Resolver resolver,
            BiConsumer<String, Exception> onFailure) {
        this.store = store;
        this.kitsu = kitsu;
        this.anilist = anilist;
        this.resolver = resolver;
        this.onFailure = onFailure;
    }

    public CachedPage cachedPopularPage(int page, Provider provider) {
        CachedPage cached = readCompatible(popularKey(page), provider);
        return cached != null ? cached : page == 1 && provider == Provider.AUTO ? store.legacyPopular() : null;
    }

    public Page loadPopularPage(int page, Provider provider, boolean forceRefresh) throws Exception {
        return loadPopularPage(page, provider, forceRefresh, value -> { });
    }

    public Page loadPopularPage(int page, Provider provider, boolean forceRefresh,
            java.util.function.Consumer<Page> partial) throws Exception {
        if (page < 1 || page > MAX_POPULAR_PAGES || (page > 1 && provider == Provider.AUTO)) {
            throw new IllegalArgumentException("La paginacion requiere una fuente conocida");
        }
        return load(popularKey(page), provider, forceRefresh, POPULAR_PAGE_SIZE, page < MAX_POPULAR_PAGES, page > 1,
                source -> source.popular(page, POPULAR_PAGE_SIZE), partial);
    }

    public Page loadCurrentSeason(boolean forceRefresh) throws Exception {
        return loadCurrentSeason(forceRefresh, value -> { });
    }

    public Page loadCurrentSeason(boolean forceRefresh, java.util.function.Consumer<Page> partial) throws Exception {
        LocalDate today = LocalDate.now();
        String season = seasonForMonth(today.getMonthValue());
        return load("home_discovery_v1_now_" + today.getYear() + "_" + season, Provider.AUTO,
                forceRefresh, 16, false, false, source -> source.currentSeason(16), partial);
    }

    public Page loadSearchedSeason(boolean forceRefresh) throws Exception {
        return loadSearchedSeason(forceRefresh, value -> { });
    }

    public Page loadSearchedSeason(boolean forceRefresh, java.util.function.Consumer<Page> partial) throws Exception {
        return load("home_discovery_v1_season_2024_spring", Provider.AUTO, forceRefresh, 16,
                false, false, source -> source.season(2024, "spring", 16), partial);
    }

    public void clearCache() { store.clear(); }

    private interface Query { AniListDiscoveryClient.TitlesPage fetch(Source source) throws Exception; }

    private Page load(String key, Provider requested, boolean force, int limit,
            boolean canHaveMore, boolean allowEmpty, Query query, java.util.function.Consumer<Page> partial) throws Exception {
        if (requested == Provider.JIKAN) throw new IOException("La API publica de Jikan fue retirada. Actualiza la primera pagina.");
        CachedPage cached = readCompatible(key, requested);
        if (!force && cached != null && cached.fresh && !cached.page.items.isEmpty()) return cached.page;

        Exception last = null;
        // La API publica de Jikan fue retirada el 1 de octubre de 2026.
        Provider[] candidates = requested == Provider.AUTO
                ? new Provider[]{Provider.ANILIST, Provider.KITSU} : new Provider[]{requested};
        for (Provider provider : candidates) {
            try {
                AniListDiscoveryClient.TitlesPage titles = query.fetch(provider == Provider.KITSU ? kitsu : anilist);
                if (titles == null || titles.titles.isEmpty()) {
                    if (allowEmpty) return new Page(new ArrayList<>(), provider, false, notice(provider));
                    throw new IOException("El proveedor no devolvio titulos");
                }
                List<AnimeItem> items = normalize(resolver.resolve(titles.titles, limit, batch -> {
                    List<AnimeItem> available = normalize(batch, limit);
                    if (!available.isEmpty()) partial.accept(new Page(available, provider,
                            canHaveMore && titles.hasNextPage, notice(provider)));
                }), limit);
                if (items.isEmpty()) {
                    if (allowEmpty) return new Page(items, provider, false, notice(provider));
                    throw new IOException("No se encontraron animes disponibles para esos titulos");
                }
                Page result = new Page(items, provider, canHaveMore && titles.hasNextPage,
                        notice(provider));
                try {
                    store.write(key, result);
                } catch (RuntimeException cacheError) {
                    onFailure.accept("cache", cacheError);
                }
                return result;
            } catch (Exception error) {
                if (error instanceof java.util.concurrent.CancellationException || Thread.currentThread().isInterrupted()) throw error;
                onFailure.accept(provider.name(), error);
                if (last != null) error.addSuppressed(last);
                last = error;
            }
        }
        throw new IOException("No se pudo actualizar el catalogo. Intenta nuevamente.", last);
    }

    private static String notice(Provider provider) {
        if (provider == Provider.KITSU) return "Fuente alternativa: Kitsu.";
        return provider == Provider.JIKAN ? "Datos guardados de Jikan; fuente retirada." : "";
    }

    private CachedPage readCompatible(String key, Provider provider) {
        CachedPage cached = store.read(key);
        if (cached != null && cached.page.provider == Provider.JIKAN) {
            cached = new CachedPage(cached.page, false);
        }
        return cached != null && (provider == Provider.AUTO || cached.page.provider == provider) ? cached : null;
    }

    static String popularKey(int page) { return "home_discovery_v1_popular_" + page; }

    static String seasonForMonth(int month) {
        return new String[]{"winter", "spring", "summer", "fall"}[(month - 1) / 3];
    }

    static List<AnimeItem> normalize(List<AnimeItem> source, int limit) {
        List<AnimeItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (source == null) return items;
        for (AnimeItem item : source) {
            if (item == null || item.getTitulo() == null || item.getTitulo().trim().isEmpty() || item.getDetailUrl() == null || item.getDetailUrl().trim().isEmpty()) continue;
            if (!seen.add(item.getDetailUrl().trim().toLowerCase(Locale.ROOT))) continue;
            item.setAnime(true);
            if (item.getFuente() == null || item.getFuente().trim().isEmpty()) item.setFuente("animeav1");
            items.add(item);
            if (items.size() >= limit) break;
        }
        return items;
    }

    private static Source kitsuSource() {
        return new Source() {
            @Override public AniListDiscoveryClient.TitlesPage popular(int page, int limit) throws Exception {
                return KitsuDiscoveryClient.popular(page, limit);
            }
            @Override public AniListDiscoveryClient.TitlesPage currentSeason(int limit) throws Exception {
                LocalDate now = LocalDate.now();
                return KitsuDiscoveryClient.season(now.getYear(), seasonForMonth(now.getMonthValue()), limit);
            }
            @Override public AniListDiscoveryClient.TitlesPage season(int year, String season, int limit) throws Exception {
                return KitsuDiscoveryClient.season(year, season, limit);
            }
        };
    }

    private static Source anilistSource() {
        return new Source() {
            @Override public AniListDiscoveryClient.TitlesPage popular(int page, int limit) throws Exception {
                return AniListDiscoveryClient.popular(page, limit);
            }
            @Override public AniListDiscoveryClient.TitlesPage currentSeason(int limit) throws Exception {
                LocalDate now = LocalDate.now();
                return AniListDiscoveryClient.season(now.getYear(), seasonForMonth(now.getMonthValue()), 1, limit);
            }
            @Override public AniListDiscoveryClient.TitlesPage season(int year, String season, int limit) throws Exception {
                return AniListDiscoveryClient.season(year, season, 1, limit);
            }
        };
    }

    private static final class LocalStore implements Store {
        private static final Set<String> KEYS = ConcurrentHashMap.newKeySet();
        private final LocalJsonCacheManager cache;
        LocalStore(LocalJsonCacheManager cache) { this.cache = cache; }

        @Override public CachedPage read(String key) {
            KEYS.add(key);
            LocalJsonCacheManager.CacheEntry entry = cache.getEntry(key);
            if (entry == null) return null;
            try {
                JsonObject json = cache.parse(entry, JsonObject.class);
                if (json == null) return null;
                String source = json.get("provider").getAsString();
                Provider provider = "jikan".equals(source) ? Provider.JIKAN
                        : "anilist".equals(source) ? Provider.ANILIST
                        : "kitsu".equals(source) ? Provider.KITSU : Provider.AUTO;
                if (provider == Provider.AUTO) return null;
                List<AnimeItem> items = GsonInstance.getInstance().fromJson(json.get("items"),
                        TypeToken.getParameterized(List.class, AnimeItem.class).getType());
                if (items == null || items.isEmpty()) return null;
                return new CachedPage(new Page(items, provider, json.get("hasMore").getAsBoolean(),
                        notice(provider)), entry.isFresh());
            } catch (RuntimeException invalidCache) {
                return null;
            }
        }

        @Override public void write(String key, Page page) {
            JsonObject json = new JsonObject();
            json.addProperty("provider", page.provider.name().toLowerCase(Locale.ROOT));
            json.addProperty("hasMore", page.hasMore);
            json.add("items", GsonInstance.getInstance().toJsonTree(page.items));
            cache.put(key, json, CACHE_TTL_MS);
            KEYS.add(key);
        }

        @Override public CachedPage legacyPopular() {
            LocalJsonCacheManager.CacheEntry entry = cache.getEntry(LocalJsonCacheManager.homeGenreKey("home:popular"));
            if (entry == null) return null;
            List<AnimeItem> items = cache.parseAnimeItemList(entry);
            if (items == null || items.isEmpty()) return null;
            return new CachedPage(new Page(items, Provider.AUTO, false,
                    "Seleccion guardada del Inicio; pendiente de actualizar el ranking."), false);
        }

        @Override public void clear() {
            for (String key : new HashSet<>(KEYS)) cache.invalidate(key);
            KEYS.clear();
        }
    }
}
