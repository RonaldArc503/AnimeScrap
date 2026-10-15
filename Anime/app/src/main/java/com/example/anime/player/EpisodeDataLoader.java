package com.example.anime.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.AnimeApp;
import com.example.anime.managers.AnimeSourceResolver;
import com.example.anime.models.AnimeItem;
import com.example.anime.network.AnimeAV1Scraper;
import com.example.anime.network.AnimeV1Scraper;
import com.example.anime.network.JKAnimeScraper;

import java.util.concurrent.ExecutorService;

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
    private final EpisodeCrossSourceResolver crossSourceResolver;
    private final AnimeSourceResolver av1SourceResolver;
    private final ExecutorService backgroundExecutor;
    private final Handler mainHandler;

    public EpisodeDataLoader(
            @NonNull Context context,
            @NonNull Callback callback,
            @NonNull EpisodeCrossSourceResolver crossSourceResolver,
            @NonNull AnimeSourceResolver av1SourceResolver,
            @NonNull ExecutorService backgroundExecutor) {
        this.context = context.getApplicationContext();
        this.callback = callback;
        this.crossSourceResolver = crossSourceResolver;
        this.av1SourceResolver = av1SourceResolver;
        this.backgroundExecutor = backgroundExecutor;
        this.mainHandler = new Handler(Looper.getMainLooper());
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
        boolean allowDisk = EpisodeUrlHelper.isAnimeAV1Source(animeItem) || EpisodeUrlHelper.shouldTryAnimeAv1BeforeJk(url, animeItem);
        return EpisodeCacheManager.getCachedEpisodeData(context, url, allowDisk);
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
        if (episodeUrl == null || episodeUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("Episode URL vacia");
        }

        String lowerUrl = episodeUrl.toLowerCase();

        if (EpisodeUrlHelper.isAnimeV1Source(animeItem) || lowerUrl.contains("animev1.com")) {
            Log.d(TAG, "fetchEpisodeDataBySource -> AnimeV1Scraper: " + episodeUrl);
            return new EpisodeFetchResult(AnimeV1Scraper.getEpisodeData(episodeUrl), false);
        }

        if (lowerUrl.contains("animeav1.com")) {
            Log.d(TAG, "fetchEpisodeDataBySource -> AnimeAV1Scraper: " + episodeUrl);
            try {
                AnimeAV1Scraper.EpisodeData av1Data = AnimeAV1Scraper.getEpisodeData(episodeUrl);
                if (av1Data != null && av1Data.servers != null && !av1Data.servers.isEmpty()) {
                    return new EpisodeFetchResult(EpisodeCrossSourceResolver.mapAnimeAV1EpisodeData(av1Data), true);
                }
                Log.w(TAG, "AnimeAV1 sin servidores disponibles para: " + episodeUrl + ". Intentando fallback pasivo a JKAnime...");
            } catch (Exception av1Error) {
                Log.w(TAG, "AnimeAV1 no disponible (" + av1Error.getMessage() + "). Intentando fallback pasivo a JKAnime...");
            }

            // Fallback pasivo a JKAnime solo si AV1 falló o no tiene servidores
            String jkEpisodeUrl = crossSourceResolver.resolveJkEpisodeUrlForAv1Episode(episodeUrl, animeItem);
            if (jkEpisodeUrl != null && !jkEpisodeUrl.isEmpty()) {
                try {
                    JKAnimeScraper.EpisodeData jkData = JKAnimeScraper.getEpisodeData(jkEpisodeUrl);
                    if (jkData != null && jkData.servers != null && !jkData.servers.isEmpty()) {
                        Log.i(TAG, "fetchEpisodeDataBySource -> JKAnimeScraper (fallback pasivo desde AV1): " + jkEpisodeUrl);
                        return new EpisodeFetchResult(jkData, false);
                    }
                    Log.w(TAG, "JKAnime sin servidores para fallback de: " + episodeUrl);
                } catch (Exception jkError) {
                    Log.w(TAG, "JKAnime fallback error: " + jkError.getMessage());
                }
            }

            throw new Exception("No se encontraron servidores en AnimeAV1 ni en el respaldo de JKAnime");
        }

        if (EpisodeUrlHelper.shouldTryAnimeAv1BeforeJk(episodeUrl, animeItem)) {
            String av1EpisodeUrl = crossSourceResolver.resolveAnimeAv1EpisodeUrlForJkEpisode(episodeUrl, animeItem, av1SourceResolver);
            if (av1EpisodeUrl != null && !av1EpisodeUrl.isEmpty()) {
                try {
                    AnimeAV1Scraper.EpisodeData av1Data = AnimeAV1Scraper.getEpisodeData(av1EpisodeUrl);
                    if (av1Data != null && av1Data.servers != null && !av1Data.servers.isEmpty()) {
                        Log.d(TAG, "fetchEpisodeDataBySource -> AnimeAV1Scraper (prioridad sobre JK): " + av1EpisodeUrl);
                        return new EpisodeFetchResult(EpisodeCrossSourceResolver.mapAnimeAV1EpisodeData(av1Data), true);
                    }
                    Log.w(TAG, "AV1 sin servidores, fallback a JKAnime: " + episodeUrl);
                } catch (Exception av1Error) {
                    Log.w(TAG, "AV1 no disponible para este episodio, fallback a JKAnime: " + av1Error.getMessage());
                }
            }
        }

        Log.d(TAG, "fetchEpisodeDataBySource -> JKAnimeScraper: " + episodeUrl);
        return new EpisodeFetchResult(JKAnimeScraper.getEpisodeData(episodeUrl), false);
    }

    public JKAnimeScraper.EpisodeData fetchBackupJkEpisodeData(String av1EpisodeUrl, @Nullable AnimeItem animeItem) throws Exception {
        String jkEpisodeUrl = crossSourceResolver.resolveJkEpisodeUrlForAv1Episode(av1EpisodeUrl, animeItem);
        if (jkEpisodeUrl == null || jkEpisodeUrl.isEmpty()) {
            throw new Exception("No se pudo resolver el episodio en JKAnime");
        }

        JKAnimeScraper.EpisodeData jkData = JKAnimeScraper.getEpisodeData(jkEpisodeUrl);
        if (jkData == null || jkData.servers == null || jkData.servers.isEmpty()) {
            throw new Exception("JKAnime no tiene servidores para este episodio");
        }
        return jkData;
    }

    public void loadEpisodeData(@Nullable final String episodeUrl, @Nullable final AnimeItem animeItem) {
        callback.onLoadStarted();

        final EpisodeCacheManager.CachedEpisodeData cached = getCachedEpisodeData(episodeUrl, animeItem);
        if (cached != null) {
            mainHandler.post(() -> {
                if (callback.isHostFinishingOrDestroyed()) return;
                callback.onEpisodeDataLoaded(cached.data, cached.fromAv1);
            });
            return;
        }

        backgroundExecutor.execute(() -> {
            try {
                EpisodeFetchResult fetchResult = fetchEpisodeDataBySource(episodeUrl, animeItem);
                JKAnimeScraper.EpisodeData data = fetchResult.data;
                cacheEpisodeData(episodeUrl, data, fetchResult.usedAnimeAv1);

                mainHandler.post(() -> {
                    if (callback.isHostFinishingOrDestroyed()) return;
                    callback.onEpisodeDataLoaded(data, fetchResult.usedAnimeAv1);
                });
            } catch (Exception e) {
                Log.e(TAG, "Error loading episode data", e);
                mainHandler.post(() -> {
                    if (callback.isHostFinishingOrDestroyed()) return;
                    callback.onEpisodeDataError(e);
                });
            }
        });
    }

    public void prefetchNextEpisode(int currentEpisodeNumber, @Nullable String animeBaseUrl, @Nullable AnimeItem animeItem) {
        if (currentEpisodeNumber <= 0 || animeBaseUrl == null || animeBaseUrl.isEmpty()) return;
        String nextUrl = callback.buildEpisodeUrl(currentEpisodeNumber + 1);
        if (nextUrl == null || nextUrl.isEmpty()) return;
        if (getCachedEpisodeData(nextUrl, animeItem) != null) return;

        AnimeApp.APP_IO.execute(() -> {
            try {
                EpisodeFetchResult nextFetch = fetchEpisodeDataBySource(nextUrl, animeItem);
                cacheEpisodeData(nextUrl, nextFetch.data, nextFetch.usedAnimeAv1);
            } catch (Exception e) {
                // Graceful: 404 means series has no more episodes (normal end of season)
                Log.d(TAG, "Prefetch no next ep (" + nextUrl + "): " + e.getMessage());
            }
        });
    }
}
