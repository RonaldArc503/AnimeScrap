package com.example.anime.home;

import android.util.Log;

import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AniListApiClient;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.KitsuDiscoveryClient;
import com.example.anime.utils.LocalJsonCacheManager;
import com.example.anime.utils.DetailArtworkState;
import com.example.anime.utils.ArtworkUrls;

import java.util.ArrayList;
import java.util.List;
import java.time.LocalDate;
import java.util.function.LongSupplier;

/** Datos y cache del carrusel. No conserva vistas ni referencias al Fragment. */
public final class HomeCarouselRepository {
    static final long CACHE_TTL_MS = 60 * 60 * 1000L;
    static final long FALLBACK_RETRY_MS = 60_000L;
    private static final MemoryCache SHARED_MEMORY = new MemoryCache();

    interface Sources {
        void appendTrending(List<AnimeItem> items) throws Exception;
        void appendSeason(List<AnimeItem> items) throws Exception;
        void appendFallback(List<AnimeItem> items) throws Exception;
    }

    interface DiskCache {
        Entry read();
        void write(List<AnimeItem> items, long ttlMs);
        void clear();
    }

    static final class Entry {
        final List<AnimeItem> items;
        final long savedAtMs;
        final boolean fresh;

        Entry(List<AnimeItem> items, long savedAtMs, boolean fresh) {
            this.items = items;
            this.savedAtMs = savedAtMs;
            this.fresh = fresh;
        }
    }

    static final class MemoryCache {
        private List<AnimeItem> items = new ArrayList<>();
        private long savedAtMs;

        synchronized Entry read() {
            return new Entry(copyItems(items), savedAtMs, false);
        }

        synchronized void put(List<AnimeItem> items, long savedAtMs) {
            this.items = copyItems(items);
            this.savedAtMs = savedAtMs;
        }

        synchronized void clear() {
            items.clear();
            savedAtMs = 0L;
        }
    }

    public static final class CachedResult {
        public final List<AnimeItem> items;
        public final boolean shouldRefresh;

        CachedResult(List<AnimeItem> items, boolean shouldRefresh) {
            this.items = items;
            this.shouldRefresh = shouldRefresh;
        }
    }

    private final DiskCache disk;
    private final MemoryCache memory;
    private final Sources sources;
    private final LongSupplier clock;

    public HomeCarouselRepository(LocalJsonCacheManager cache, AnimeSourceResolver resolver) {
        this(new DiskCache() {
            @Override public Entry read() {
                cache.invalidate("home_carousel"); // Cache anterior: podia guardar banners como posters.
                LocalJsonCacheManager.CacheEntry entry = cache.getEntry(LocalJsonCacheManager.KEY_HOME_CAROUSEL);
                return entry == null ? null : new Entry(cache.parseAnimeItemList(entry), entry.savedAtMs, entry.isFresh());
            }
            @Override public void write(List<AnimeItem> items, long ttlMs) {
                cache.putAnimeItemList(LocalJsonCacheManager.KEY_HOME_CAROUSEL, items, ttlMs);
            }
            @Override public void clear() {
                cache.invalidate(LocalJsonCacheManager.KEY_HOME_CAROUSEL);
            }
        }, SHARED_MEMORY, new LiveSources(resolver), System::currentTimeMillis);
    }

    // Dependencias sustituibles para probar cache y alternativas sin red ni Android.
    HomeCarouselRepository(DiskCache disk, MemoryCache memory, Sources sources, LongSupplier clock) {
        this.disk = disk;
        this.memory = memory;
        this.sources = sources;
        this.clock = clock;
    }

    public CachedResult readCache(boolean forceRefresh) {
        Entry cached = memory.read();
        if (!hasValidImages(cached.items)) {
            memory.clear();
            cached = memory.read();
        }
        if (forceRefresh) return new CachedResult(new ArrayList<>(), true);
        if (!cached.items.isEmpty() && cached.savedAtMs > 0L
                && clock.getAsLong() - cached.savedAtMs <= ttlFor(cached.items)) {
            return new CachedResult(cached.items, false);
        }

        Entry stored = disk.read();
        if (stored != null) {
            if (!hasValidImages(stored.items)) {
                disk.clear();
                memory.clear();
            } else if (stored.items != null && !stored.items.isEmpty()) {
                memory.put(stored.items, stored.savedAtMs > 0L ? stored.savedAtMs : clock.getAsLong());
                return new CachedResult(copyItems(stored.items), !stored.fresh
                        || clock.getAsLong() - stored.savedAtMs > ttlFor(stored.items));
            }
        }
        return new CachedResult(new ArrayList<>(), true);
    }

    /** Solo obtencion de datos; quien solicita decide si el resultado sigue vigente. */
    public List<AnimeItem> fetchFresh() {
        List<AnimeItem> featured = new ArrayList<>();
        // LiveSources registra los errores de cada proveedor y conserva los resultados parciales.
        try { sources.appendTrending(featured); } catch (Exception ignored) { }
        if (featured.size() < 4) {
            try { sources.appendSeason(featured); } catch (Exception ignored) { }
        }
        if (featured.size() < 4) {
            try { sources.appendFallback(featured); } catch (Exception ignored) { }
        }
        return featured;
    }

    public void saveFresh(List<AnimeItem> items) {
        if (items == null || items.isEmpty()) return;
        memory.put(items, clock.getAsLong());
        disk.write(items, ttlFor(items));
    }

    public void clearCache() {
        memory.clear();
        disk.clear();
    }

    static boolean needsArtworkUpgrade(List<AnimeItem> items) {
        if (items == null) return false;
        for (AnimeItem item : items) {
            if (item != null && (ArtworkUrls.isProviderThumbnail(item.getImagenUrl())
                    || !ArtworkUrls.isUsable(item.getImagenUrl()))) return true;
        }
        return false;
    }

    private static long ttlFor(List<AnimeItem> items) {
        return needsArtworkUpgrade(items) ? FALLBACK_RETRY_MS : CACHE_TTL_MS;
    }

    private static boolean hasValidImages(List<AnimeItem> items) {
        if (items == null) return true;
        for (AnimeItem item : items) {
            if (item == null) return false;
            // Shared catalogs can contain an exact renewable ID instead of a signed URL.
            if ((item.getImagenUrl() == null || item.getImagenUrl().isEmpty())
                    && item.getKitsuAnimeId().matches("[0-9]+")) continue;
            if (!isUsableImageUrl(item.getImagenUrl())
                    || !DetailArtworkState.isPosterUrl(item.getImagenUrl())) return false;
        }
        return true;
    }

    private static boolean isUsableImageUrl(String url) {
        if (url == null || url.trim().isEmpty()) return false;
        if (url.contains("pandrama.online") || url.contains("animev1.com")) return false;
        return url.startsWith("http://") || url.startsWith("https://");
    }

    static List<AnimeItem> copyItems(List<AnimeItem> source) {
        List<AnimeItem> copies = new ArrayList<>();
        if (source == null) return copies;
        for (AnimeItem item : source) {
            if (item == null) {
                copies.add(null);
                continue;
            }
            AnimeItem copy = new AnimeItem(item.getTitulo(), item.getEpisodio(),
                    item.getImagenUrl(), item.getDetailUrl(), item.getDayOfWeek());
            copy.setAnime(item.isAnime());
            copy.setHasLatino(false);
            copy.setDublado(false);
            copy.setFuente(item.getFuente());
            copy.setSinopsis(item.getSinopsis());
            copy.setAnimePosterUrl(item.getAnimePosterUrl());
            copy.setKitsuAnimeId(item.getKitsuAnimeId());
            copy.setAnimeBannerUrl(item.getAnimeBannerUrl());
            copy.setSeasonUrls(item.getSeasonUrls() == null ? new ArrayList<>() : new ArrayList<>(item.getSeasonUrls()));
            copies.add(copy);
        }
        return copies;
    }

    private static final class LiveSources implements Sources {
        private final AnimeSourceResolver animeSourceResolver;

        LiveSources(AnimeSourceResolver resolver) {
            this.animeSourceResolver = resolver;
        }

        @Override public void appendTrending(List<AnimeItem> featured) {
            // Prefer the largest official portrait supplied by AniList.
            try {
                List<AniListApiClient.AniListMedia> trending = AniListApiClient.fetchTrending(12);
                if (trending != null && !trending.isEmpty()) {
                    for (AniListApiClient.AniListMedia media : trending) {
                        if (featured.size() >= 10) break;
                        try {
                            AnimeItem resolved = animeSourceResolver != null
                                    ? animeSourceResolver.resolveAniListToAnimeAV1(media)
                                    : null;
                            if (resolved != null) {
                                featured.add(resolved);
                            }
                        } catch (Exception e) {
                            Log.w("HomeFragment", "Error resolviendo anime de AniList: " + media.getPreferredTitle(), e);
                        }
                    }
                }
            } catch (Exception e) {
                Log.w("HomeFragment", "Error consultando trending en AniList", e);
            }
        }

        @Override public void appendSeason(List<AnimeItem> featured) {
            try {
                LocalDate now = LocalDate.now();
                List<KitsuDiscoveryClient.Anime> seasonPopular = KitsuDiscoveryClient.featuredSeason(
                        now.getYear(), HomeDiscoveryRepository.seasonForMonth(now.getMonthValue()), 15);
                if (seasonPopular != null && !seasonPopular.isEmpty()) {
                    for (KitsuDiscoveryClient.Anime anime : seasonPopular) {
                        if (featured.size() >= 10) break;
                        try {
                            AnimeItem resolved = animeSourceResolver != null
                                    ? animeSourceResolver.resolvePreferAnimeAV1(anime.title)
                                    : null;
                            if (resolved != null) {
                                if (!anime.image.isEmpty()) resolved.setImagenUrl(anime.image);
                                resolved.setAnimePosterUrl(resolved.getImagenUrl());
                                resolved.setAnimeBannerUrl(anime.banner);
                                if (!anime.synopsis.isEmpty()) resolved.setSinopsis(anime.synopsis);
                                resolved.setEpisodio("DESTACADO");
                                boolean alreadyAdded = false;
                                for (AnimeItem existing : featured) {
                                    if (existing != null && existing.getDetailUrl() != null
                                            && existing.getDetailUrl().equalsIgnoreCase(resolved.getDetailUrl())) {
                                        alreadyAdded = true;
                                        break;
                                    }
                                }
                                if (!alreadyAdded) featured.add(resolved);
                            }
                        } catch (Exception e) {
                            Log.w("HomeFragment", "Error resolviendo anime de Kitsu para carrusel: " + anime.title, e);
                        }
                    }
                }
            } catch (Exception e) {
                Log.w("HomeFragment", "Error consultando temporada actual en Kitsu", e);
            }
        }

        @Override public void appendFallback(List<AnimeItem> featured) {
            try {
                List<AnimeItem> av1Fallback = AnimeAV1Scraper.fetchByGenre("accion", 1, 8);
                for (AnimeItem item : av1Fallback) {
                    if (item == null) continue;
                    item.setAnime(true);
                    item.setFuente("animeav1");
                    if (item.getEpisodio() == null || item.getEpisodio().isEmpty()) {
                        item.setEpisodio("DESTACADO");
                    }
                    // Enriquecer fallback con arte HD de AniList o Kitsu
                    try {
                        AniListApiClient.Artwork art = AniListApiClient.fetchArtwork(0, item.getTitulo());
                        if (art != null && !art.getBestCarouselImage().isEmpty()) {
                            item.setImagenUrl(art.getBestCarouselImage());
                        }
                        if (art != null) item.setAnimeBannerUrl(art.bannerImage);
                    } catch (Exception e) {
                        Log.w("HomeFragment", "Error enriqueciendo fallback con AniList HD", e);
                    }

                    boolean alreadyAdded = false;
                    for (AnimeItem existing : featured) {
                        if (existing != null && existing.getDetailUrl() != null
                                && existing.getDetailUrl().equalsIgnoreCase(item.getDetailUrl())) {
                            alreadyAdded = true;
                            break;
                        }
                    }
                    if (!alreadyAdded) {
                        item.setAnimePosterUrl(item.getImagenUrl());
                        featured.add(item);
                    }
                    if (featured.size() >= 8) break;
                }
            } catch (Exception e) {
                Log.w("HomeFragment", "Fallback de AnimeAV1 para carrusel fallo", e);
            }
        }
    }
}
