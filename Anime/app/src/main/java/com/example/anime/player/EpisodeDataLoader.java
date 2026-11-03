package com.example.anime.player;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.AnimeApp;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.JKAnimeScraper;
import com.example.anime.network.CancelableNetworkTask;

import java.util.concurrent.ExecutorService;
import java.util.Locale;

/**
 * Gestor desacoplado de carga y obtención de datos de episodios (Fase 17):
 * - Consulta y resolución de fuentes (AnimeV1, AnimeAV1, JKAnime con fallback pasivo).
 * - Orquestación de caché en memoria y caché en disco (EpisodeCacheManager).
 * - Prefetch anticipado del siguiente episodio en segundo plano.
 * - Despacho de estados (inicio, éxito, error) hacia el hilo principal mediante Callback.
 */
public class EpisodeDataLoader {

    private static final String TAG = "EpisodeDataLoader";

    public static final class EpisodeFetchResult {
        public final JKAnimeScraper.EpisodeData data;
        public final boolean usedAnimeAv1;

        public EpisodeFetchResult(JKAnimeScraper.EpisodeData data, boolean usedAnimeAv1) {
            this.data = data;
            this.usedAnimeAv1 = usedAnimeAv1;
        }
    }

    public interface Callback {
        boolean isHostFinishingOrDestroyed();
        void onLoadStarted();
        void onEpisodeDataLoaded(@NonNull JKAnimeScraper.EpisodeData data, boolean fromAv1);
        void onEpisodeDataError(@NonNull Exception error);
        String buildEpisodeUrl(int episodeNumber);
    }

    private final Context context;
    private final Callback callback;
    private final ExecutorService backgroundExecutor;
    private final EpisodePlayerScheduler mainHandler;
    private final EpisodeSourceSelector sourceSelector;
    private volatile long generation;
    private volatile boolean released;
    private boolean foreground = true;
    private Runnable pendingDelivery;
    private CancelableNetworkTask pendingLoad;
    private CancelableNetworkTask pendingPrefetch;
    private String prefetchedUrl;

    public EpisodeDataLoader(
            @NonNull Context context,
            @NonNull Callback callback,
            @NonNull EpisodeCrossSourceResolver crossSourceResolver,
            @NonNull AnimeSourceResolver av1SourceResolver,
            @NonNull ExecutorService backgroundExecutor) {
        this(context, callback, backgroundExecutor, createSourceSelector(crossSourceResolver, av1SourceResolver),
                EpisodePlayerScheduler.mainThread());
    }

    EpisodeDataLoader(Context context, Callback callback, ExecutorService backgroundExecutor,
            EpisodeSourceSelector sourceSelector, EpisodePlayerScheduler scheduler) {
        this.context = context == null ? null : context.getApplicationContext();
        this.callback = callback;
        this.backgroundExecutor = backgroundExecutor;
        this.mainHandler = scheduler;
        this.sourceSelector = sourceSelector;
    }

    private static EpisodeSourceSelector createSourceSelector(EpisodeCrossSourceResolver crossSourceResolver,
            AnimeSourceResolver av1SourceResolver) {
        return new EpisodeSourceSelector(new EpisodeSourceSelector.Backend() {
            @Override public String resolveAv1(String url, AnimeItem item) {
                if (url.toLowerCase(Locale.ROOT).contains("animeav1.com")) return url;
                return crossSourceResolver.resolveAnimeAv1EpisodeUrlForJkEpisode(url, item, av1SourceResolver);
            }
            @Override public String resolveJk(String url, AnimeItem item) {
                if (EpisodeUrlHelper.shouldTryAnimeAv1BeforeJk(url, item)) return url;
                return crossSourceResolver.resolveJkEpisodeUrlForAv1Episode(url, item);
            }
            @Override public JKAnimeScraper.EpisodeData av1(String url) throws Exception {
                return EpisodeCrossSourceResolver.mapAnimeAV1EpisodeData(AnimeAV1Scraper.getEpisodeData(url));
            }
            @Override public JKAnimeScraper.EpisodeData jk(String url, boolean fresh) throws Exception {
                if (fresh) JKAnimeScraper.invalidateEpisodeCache(url);
                return JKAnimeScraper.getEpisodeData(url);
            }
        });
    }

    public EpisodeDataLoader(
            @NonNull Context context,
            @NonNull Callback callback,
            @NonNull ExecutorService backgroundExecutor) {
        this(context, callback, new EpisodeCrossSourceResolver(), new AnimeSourceResolver(), backgroundExecutor);
    }

    @Nullable
    public EpisodeCacheManager.CachedEpisodeData getCachedEpisodeData(@Nullable String url, @Nullable AnimeItem animeItem) {
        if (url == null || url.trim().isEmpty()) return null;
        boolean allowDisk = url.toLowerCase(Locale.ROOT).contains("animeav1.com")
                || EpisodeUrlHelper.isAnimeAV1Source(animeItem) || EpisodeUrlHelper.shouldTryAnimeAv1BeforeJk(url, animeItem);
        EpisodeCacheManager.CachedEpisodeData cached = EpisodeCacheManager.getCachedEpisodeData(context, url, allowDisk);
        // A backup is useful only for the active attempt. New playback must reconsider AV1.
        return cached != null && allowDisk && !cached.fromAv1 ? null : cached;
    }

    public void cacheEpisodeData(String url, JKAnimeScraper.EpisodeData data, boolean fromAv1) {
        EpisodeCacheManager.cacheEpisodeData(context, url, data, fromAv1);
    }

    public void saveEpisodeDiskCache(String url, JKAnimeScraper.EpisodeData data) {
        EpisodeCacheManager.saveEpisodeDiskCache(context, url, data);
    }

    @Nullable
    public JKAnimeScraper.EpisodeData loadEpisodeDiskCache(String url) {
        return EpisodeCacheManager.loadEpisodeDiskCache(context, url);
    }

    public void evictExpiredDiskCache() {
        EpisodeCacheManager.evictExpiredDiskCache(context);
    }

    public EpisodeFetchResult fetchEpisodeDataBySource(@Nullable String episodeUrl, @Nullable AnimeItem animeItem) throws Exception {
        return fetchEpisodeDataBySource(episodeUrl, animeItem, false);
    }

    private EpisodeFetchResult fetchEpisodeDataBySource(String episodeUrl, AnimeItem animeItem, boolean fresh) throws Exception {
        if (episodeUrl == null || episodeUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("Episode URL vacia");
        }

        String lowerUrl = episodeUrl.toLowerCase(Locale.ROOT);

        if (EpisodeUrlHelper.isAnimeV1Source(animeItem) || lowerUrl.contains("animev1.com")) {
            Log.d(TAG, "fetchEpisodeDataBySource -> AnimeV1Scraper: " + episodeUrl);
            return new EpisodeFetchResult(AnimeV1Scraper.getEpisodeData(episodeUrl), false);
        }

        if (lowerUrl.contains("animeav1.com") || EpisodeUrlHelper.shouldTryAnimeAv1BeforeJk(episodeUrl, animeItem)) {
            return sourceSelector.fetch(episodeUrl, animeItem, fresh);
        }

        /* Other explicitly selected providers retain their own routing. */
        Log.d(TAG, "fetchEpisodeDataBySource -> JKAnimeScraper: " + episodeUrl);
        return new EpisodeFetchResult(JKAnimeScraper.getEpisodeData(episodeUrl), false);
    }

    public JKAnimeScraper.EpisodeData fetchBackupJkEpisodeData(String url, @Nullable AnimeItem animeItem) throws Exception {
        sourceSelector.playbackFailed(url, true);
        EpisodeCacheManager.invalidate(context, url);
        return sourceSelector.fetchSource(url, animeItem, false, true);
    }

    /** Manual discovery must not mark AV1 failed or invalidate its working episode cache. */
    public JKAnimeScraper.EpisodeData fetchAdditionalJkEpisodeData(String url, @Nullable AnimeItem animeItem) throws Exception {
        return sourceSelector.fetchSource(url, animeItem, false, true);
    }

    public JKAnimeScraper.EpisodeData fetchRecoveredAv1EpisodeData(String url, @Nullable AnimeItem animeItem) throws Exception {
        sourceSelector.playbackFailed(url, false);
        EpisodeCacheManager.invalidate(context, url);
        return sourceSelector.fetchSource(url, animeItem, true, true);
    }

    public void loadEpisodeData(@Nullable final String episodeUrl, @Nullable final AnimeItem animeItem) {
        loadEpisodeData(episodeUrl, animeItem, false);
    }

    public void loadEpisodeData(@Nullable final String episodeUrl, @Nullable final AnimeItem animeItem, boolean fresh) {
        if (released) return;
        final long request = ++generation;
        if (pendingLoad != null) pendingLoad.cancel(true);
        if (pendingPrefetch != null) pendingPrefetch.cancel(true);
        prefetchedUrl = null;
        pendingDelivery = null;
        callback.onLoadStarted();
        pendingLoad = new CancelableNetworkTask(() -> {
            try {
                if (!isCurrent(request)) return;
                if (fresh) EpisodeCacheManager.invalidate(context, episodeUrl);
                EpisodeCacheManager.CachedEpisodeData cached = fresh ? null : getCachedEpisodeData(episodeUrl, animeItem);
                if (cached != null) {
                    mainHandler.post(() -> deliver(request,
                            () -> callback.onEpisodeDataLoaded(cached.data, cached.fromAv1)));
                    return;
                }
                EpisodeFetchResult fetchResult = fetchEpisodeDataBySource(episodeUrl, animeItem, fresh);
                if (!isCurrent(request)) return;
                JKAnimeScraper.EpisodeData data = fetchResult.data;
                cacheEpisodeData(episodeUrl, data, fetchResult.usedAnimeAv1);

                mainHandler.post(() -> {
                    if (!isCurrent(request)) return;
                    deliver(request, () -> callback.onEpisodeDataLoaded(data, fetchResult.usedAnimeAv1));
                });
            } catch (Exception e) {
                Log.e(TAG, "Error loading episode data", e);
                mainHandler.post(() -> {
                    if (!isCurrent(request)) return;
                    deliver(request, () -> callback.onEpisodeDataError(e));
                });
            }
        });
        backgroundExecutor.execute(pendingLoad);
    }

    private boolean isCurrent(long request) {
        return !released && generation == request && !callback.isHostFinishingOrDestroyed();
    }

    private void deliver(long request, Runnable result) {
        if (!isCurrent(request)) return;
        if (foreground) result.run();
        else pendingDelivery = () -> { if (isCurrent(request)) result.run(); };
    }

    public void setForeground(boolean active) {
        foreground = active;
        if (active && pendingDelivery != null) {
            Runnable result = pendingDelivery;
            pendingDelivery = null;
            result.run();
        }
    }

    public void release() {
        released = true;
        generation++;
        if (pendingLoad != null) pendingLoad.cancel(true);
        if (pendingPrefetch != null) pendingPrefetch.cancel(true);
        pendingDelivery = null;
        mainHandler.clear();
    }

    public void prefetchNextEpisode(int currentEpisodeNumber, @Nullable String animeBaseUrl, @Nullable AnimeItem animeItem) {
        if (currentEpisodeNumber <= 0 || animeBaseUrl == null || animeBaseUrl.isEmpty()) return;
        String nextUrl = callback.buildEpisodeUrl(currentEpisodeNumber + 1);
        if (nextUrl == null || nextUrl.isEmpty()) return;
        if (nextUrl.equals(prefetchedUrl)) return;
        prefetchedUrl = nextUrl;
        final long request = generation;

        if (pendingPrefetch != null) pendingPrefetch.cancel(true);
        pendingPrefetch = new CancelableNetworkTask(() -> {
            try {
                if (!isCurrent(request) || getCachedEpisodeData(nextUrl, animeItem) != null) return;
                EpisodeFetchResult nextFetch = fetchEpisodeDataBySource(nextUrl, animeItem);
                if (!isCurrent(request)) return;
                cacheEpisodeData(nextUrl, nextFetch.data, nextFetch.usedAnimeAv1);
            } catch (Exception e) {
                // Graceful: 404 means series has no more episodes (normal end of season)
                Log.d(TAG, "Prefetch no next ep (" + nextUrl + "): " + e.getMessage());
            }
        });
        AnimeApp.APP_IO.execute(pendingPrefetch);
    }
}
