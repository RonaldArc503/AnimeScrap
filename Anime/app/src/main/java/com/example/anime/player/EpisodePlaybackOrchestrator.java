package com.example.anime.player;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.anime.models.AnimeItem;
import com.example.anime.models.Server;
import com.example.anime.network.JKAnimeScraper;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;

/**
 * Orquestador desacoplado de selección, arranque y transición de reproductores (Fase 22).
 *
 * Responsabilidades:
 * - Conmutación entre servidores (playServer) y reseteo coordinado de estado.
 * - Inicio híbrido rápido (Fast-Start) con arranque inmediato en WebView y migración a ExoPlayer.
 * - Mecanismos de reintento y fallback en cascada (tryNextServer, fallbackToWebView).
 * - Conmutación en tiempo real a respaldo JKAnime cuando los servidores principales fallan (attemptRuntimeFallbackToJk).
 */
public final class EpisodePlaybackOrchestrator {

    private static final String TAG = "EpisodePlaybackOrch";
    public static final long SERVER_PRELOAD_DELAY_MS = 200L;

    public interface Callback {
        boolean isHostFinishing();
        boolean isHostDestroyed();
        int getCurrentServerIndex();
        void setCurrentServerIndex(int index);
        boolean isPlaying();
        void setPlaying(boolean playing);
        boolean isUserPaused();
        void setUserPaused(boolean paused);
        boolean isPageLoadedSuccessfully();
        void setPageLoadedSuccessfully(boolean loaded);
        void setAutoNextTriggered(boolean triggered);
        void setCurrentServerStartedAtMs(long startedAtMs);
        List<Server> getServerList();
        Set<Integer> getAttemptedAutoServerIndexes();
        void addAttemptedAutoServerIndex(int index);
        void clearAttemptedAutoServerIndexes();
        int getServerRetryCount();
        void setServerRetryCount(int count);
        boolean isRuntimeFallbackAttempted();
        void setRuntimeFallbackAttempted(boolean attempted);
        boolean isCurrentEpisodeAv1Playback();
        void setCurrentEpisodeUsesAv1Data(boolean usesAv1);
        boolean isLatinoYTSource();
        boolean isAnimeV1Source();
        int resolveNextServerIndex();
        List<Server> sortServersByPriority(List<Server> servers);
        @Nullable AnimeItem getAnimeItem();
        long getExoPlayerPosition();
        void setExoPlayerPosition(long positionMs);
        float getLastKnownWebCurrentTimeSec();
        void setLastKnownWebCurrentTimeSec(float sec);
        void invalidatePlaybackTiming();
        void incrementWebBootstrapGeneration();
        void removeRevealPlaybackCallbacks();
        void resetAutoplayState();
        void resetWebTimingProgress();
        void resetWebFullscreenState();
        void cancelWebPlaybackProbe();
        void setCurrentPlaybackHost(@NonNull String host);
        void hideNextEpisodeOverlay();
        void hidePlayerControlsImmediate();
        void showTryingServerUi(int position, @NonNull String serverName);
        void showConnectingBackupServerUi();
        void onAllServersFailed();
        void playWithWebView(@NonNull String embedUrl);
        void playWithExoPlayer(@NonNull String directUrl);
        void stopExoStallMonitor();
        void releaseExoPlayer();
        void resetErrorRetryCount();
        void postDelayedToWebView(@NonNull Runnable r, long delayMs);
        @Nullable EpisodeDataLoader getDataLoader();
        void onBackupServersReady(@NonNull List<Server> backupServers, long resumeMs);
    }

    private final Callback callback;
    private final ExecutorService executor;
    private final Handler mainHandler;

    public EpisodePlaybackOrchestrator(@NonNull Callback callback, @NonNull ExecutorService executor) {
        this.callback = callback;
        this.executor = executor;
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public void playServer(int position) {
        List<Server> servers = callback.getServerList();
        if (position < 0 || position >= servers.size()) {
            callback.onAllServersFailed();
            return;
        }
        if (position == 0) callback.setServerRetryCount(0);

        Server server = servers.get(position);
        final int requestedPosition = position;
        callback.invalidatePlaybackTiming();
        callback.incrementWebBootstrapGeneration();
        callback.removeRevealPlaybackCallbacks();
        callback.addAttemptedAutoServerIndex(position);
        callback.setCurrentServerIndex(position);
        callback.setPlaying(false);
        callback.setUserPaused(false);
        callback.resetErrorRetryCount();
        callback.setPageLoadedSuccessfully(false);
        callback.setAutoNextTriggered(false);
        callback.setCurrentServerStartedAtMs(System.currentTimeMillis());
        callback.resetAutoplayState();
        callback.resetWebTimingProgress();
        callback.resetWebFullscreenState();
        callback.cancelWebPlaybackProbe();
        callback.setCurrentPlaybackHost("");
        callback.hideNextEpisodeOverlay();
        callback.hidePlayerControlsImmediate();
        callback.showTryingServerUi(position, server.getNombre());

        if (EpisodeServerPriorityManager.isFastStartPreferredServer(server, callback.isCurrentEpisodeAv1Playback())) {
            Log.d(TAG, "[playServer] Fast start hybrid preferred server: " + server.getNombre());
            mainHandler.post(() -> {
                if (callback.getCurrentServerIndex() != requestedPosition) return;
                Log.d(TAG, "[playServer] WebView fast start: " + server.getEmbedUrl());
                callback.playWithWebView(server.getEmbedUrl());
            });
            executor.execute(() -> {
                String directUrl = null;
                try {
                    directUrl = JKAnimeScraper.extractDirectVideoUrl(server.getEmbedUrl());
                } catch (Exception ignored) {}
                final String finalDirectUrl = directUrl;
                mainHandler.post(() -> {
                    if (callback.getCurrentServerIndex() != requestedPosition || callback.isPlaying()) return;
                    if (EpisodeServerPriorityManager.isDirectPlayableVideoUrl(finalDirectUrl)) {
                        Log.d(TAG, "[playServer] Fast upgrade to ExoPlayer: " + finalDirectUrl);
                        callback.playWithExoPlayer(finalDirectUrl);
                    }
                });
            });
            return;
        }

        executor.execute(() -> {
            String directUrl = null;
            String embed = server.getEmbedUrl() == null ? "" : server.getEmbedUrl().toLowerCase();
            boolean isLatinoTeraOnePhp = embed.contains("latinoyt.com/new/play/one.php");

            if (!isLatinoTeraOnePhp && !callback.isAnimeV1Source()) {
                try {
                    directUrl = JKAnimeScraper.extractDirectVideoUrl(server.getEmbedUrl());
                } catch (Exception ignored) {}
            }

            final String finalUrl = directUrl;
            mainHandler.postDelayed(() -> {
                if (callback.getCurrentServerIndex() != requestedPosition) return;
                String lowerName = server.getNombre() != null ? server.getNombre().toLowerCase() : "";
                String lowerEmbed = server.getEmbedUrl() != null ? server.getEmbedUrl().toLowerCase() : "";
                boolean isMoonServer = lowerName.contains("moon") || lowerName.contains("descargar") || lowerEmbed.contains("filemoon") || lowerEmbed.contains("moonplayer");
                boolean preferWebViewForThisSource = !callback.isLatinoYTSource();

                if (EpisodeServerPriorityManager.isDirectPlayableVideoUrl(finalUrl)) {
                    Log.d(TAG, "[playServer] ExoPlayer: " + finalUrl);
                    callback.playWithExoPlayer(finalUrl);
                } else {
                    Log.d(TAG, "[playServer] WebView: " + server.getEmbedUrl());
                    callback.playWithWebView(server.getEmbedUrl());

                    boolean canAutoSwitchToExo = !preferWebViewForThisSource && !isMoonServer &&
                            (server.getNombre().contains("Streamwish") || server.getNombre().contains("VOE"));
                    if (canAutoSwitchToExo) {
                        callback.postDelayedToWebView(() -> {
                            if (callback.getCurrentServerIndex() == requestedPosition && !callback.isPlaying() && callback.isPageLoadedSuccessfully()) {
                                executor.execute(() -> {
                                    String retryUrl = null;
                                    try {
                                        retryUrl = JKAnimeScraper.extractDirectVideoUrl(server.getEmbedUrl());
                                    } catch (Exception ignored) {}
                                    final String fru = retryUrl;
                                    mainHandler.post(() -> {
                                        if (callback.getCurrentServerIndex() != requestedPosition || callback.isPlaying() || callback.isHostFinishing() || callback.isHostDestroyed()) return;
                                        if (EpisodeServerPriorityManager.isDirectPlayableVideoUrl(fru)) {
                                            callback.playWithExoPlayer(fru);
                                        }
                                    });
                                });
                            }
                        }, 3000L);
                    }
                }
            }, SERVER_PRELOAD_DELAY_MS);
        });
    }

    public void tryNextServer() {
        int retryCount = callback.getServerRetryCount() + 1;
        callback.setServerRetryCount(retryCount);
        callback.cancelWebPlaybackProbe();
        int next = callback.resolveNextServerIndex();
        if (next >= 0) {
            playServer(next);
        } else {
            if (callback.isCurrentEpisodeAv1Playback() && !callback.isRuntimeFallbackAttempted()) {
                attemptRuntimeFallbackToJk();
            } else {
                callback.onAllServersFailed();
            }
        }
    }

    public void attemptRuntimeFallbackToJk() {
        if (callback.isRuntimeFallbackAttempted()) return;
        callback.setRuntimeFallbackAttempted(true);

        final long resumeMs = (callback.getExoPlayerPosition() > 0)
                ? callback.getExoPlayerPosition() : (long)(callback.getLastKnownWebCurrentTimeSec() * 1000f);
        final AnimeItem animeItem = callback.getAnimeItem();
        final String currentEpUrl = animeItem != null ? animeItem.getDetailUrl() : "";

        Log.i(TAG, "Todos los servidores de AnimeAV1 fallaron. Iniciando conmutacion en tiempo real a JKAnime...");
        callback.showConnectingBackupServerUi();

        executor.execute(() -> {
            try {
                EpisodeDataLoader dataLoader = callback.getDataLoader();
                JKAnimeScraper.EpisodeData jkData = dataLoader != null
                        ? dataLoader.fetchBackupJkEpisodeData(currentEpUrl, animeItem)
                        : null;
                if (jkData == null || jkData.servers == null || jkData.servers.isEmpty()) {
                    throw new Exception("JKAnime no tiene servidores para este episodio");
                }

                mainHandler.post(() -> {
                    if (callback.isHostFinishing() || callback.isHostDestroyed()) return;
                    Log.i(TAG, "Respaldo JKAnime listo con " + jkData.servers.size() + " servidores. Reanudando en " + resumeMs + "ms");
                    callback.setCurrentEpisodeUsesAv1Data(false);
                    callback.clearAttemptedAutoServerIndexes();
                    callback.setServerRetryCount(0);
                    List<Server> sorted = callback.sortServersByPriority(jkData.servers);
                    callback.onBackupServersReady(sorted, resumeMs);

                    if (!sorted.isEmpty()) {
                        playServer(0);
                    } else {
                        callback.onAllServersFailed();
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "Fallo al conectar con servidor de respaldo JKAnime: " + e.getMessage());
                mainHandler.post(() -> {
                    if (callback.isHostFinishing() || callback.isHostDestroyed()) return;
                    callback.onAllServersFailed();
                });
            }
        });
    }

    public void fallbackToWebView() {
        int currentIndex = callback.getCurrentServerIndex();
        List<Server> servers = callback.getServerList();
        if (currentIndex >= 0 && currentIndex < servers.size()) {
            Server server = servers.get(currentIndex);
            if (server != null && server.getEmbedUrl() != null) {
                callback.stopExoStallMonitor();
                callback.releaseExoPlayer();
                callback.playWithWebView(server.getEmbedUrl());
            }
        }
    }

    public void release() {
        mainHandler.removeCallbacksAndMessages(null);
    }
}
