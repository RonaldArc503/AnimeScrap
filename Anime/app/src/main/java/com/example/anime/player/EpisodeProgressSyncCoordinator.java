package com.example.anime.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.ValueCallback;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;

import com.example.anime.ContinueWatchingManager;
import com.example.anime.WatchedManager;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.sync.SyncEngine;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.CanonicalAnimeUtil;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Coordinador desacoplado de sincronización y persistencia de progreso del reproductor:
 * - Persistencia asíncrona en base de datos local (Room) vía LocalPersistenceManager.
 * - Despacho throttled de sincronización en la nube (Firestore) vía SyncEngine.
 * - Sincronización continua de SharedPreferences y puente de ContinueWatching al Historial.
 * - Bucle de guardado automático periódico (AutoSave Loop) con validación de umbral 5%.
 * - Captura y persistencia de progreso final al salir (persistProgressAndFinish).
 *
 * Extraído de EpisodeDetailActivity para modularización quirúrgica segura (Fase 12).
 */
public class EpisodeProgressSyncCoordinator {

    private static final String TAG = "EpisodeProgressSync";

    public static final long CLOUD_PROGRESS_SYNC_MIN_INTERVAL_MS = 180_000L;
    public static final long CONTINUE_HISTORY_BRIDGE_MIN_INTERVAL_MS = 25_000L;
    public static final long CONTINUE_HISTORY_BRIDGE_MIN_PROGRESS_DELTA_MS = 12_000L;
    public static final long MIN_PROGRESS_DELTA_MS = 2000L;
    public static final long WEB_PROGRESS_SAVE_MIN_INTERVAL_MS = 5000L;

    public interface SyncCallback {
        @Nullable
        AnimeItem getAnimeItem();

        int getCurrentEpisodeNumber();

        boolean isManagersInitialized();


        boolean isExoPlayerActive();

        boolean isWebPlayerActive();

        long getExoPosition();

        long getExoDuration();

        float getWebCurrentTimeSec();

        float getWebDurationSec();

        boolean isWebJsEvalInFlight();

        long getLastWebPlaybackProgressAt();

        boolean isReplayFromStartRequested();

        boolean isEpisodeMarkedWatched();

        long getVideoDurationMs();

        void onBridgeToHistory(@NonNull AnimeItem item);

        void onThreshold5PercentReached();

        void onMarkEpisodeWatched();

        void onSaveWebViewProgress(@Nullable String episodeUrl);

        void evaluateWebJavascript(@NonNull String script, @NonNull ValueCallback<String> callback);

        boolean isActivityFinishingOrDestroyed();

        void finishActivity();
    }

    private final Context context;
    private final LocalPersistenceManager localPersistenceManager;
    private final SyncCallback callback;
    private final EpisodePlaybackState playbackState;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Handler progressSaveHandler = new Handler(Looper.getMainLooper());
    @Nullable
    private Runnable progressSaver;

    private final ExecutorService cloudSyncExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean cloudSyncInFlight = new AtomicBoolean(false);
    private long lastCloudProgressSyncAt = 0L;

    private long lastSavedPlaybackPositionMs = -1L;
    private long lastContinueHistoryBridgeAtMs = 0L;
    private long lastContinueHistoryBridgeProgressMs = -1L;
    private String lastContinueHistoryBridgeUrl = "";

    public EpisodeProgressSyncCoordinator(
            @NonNull Context context,
            @Nullable LocalPersistenceManager localPersistenceManager,
            @NonNull SyncCallback callback, EpisodePlaybackState playbackState) {
        this.context = context.getApplicationContext();
        this.localPersistenceManager = localPersistenceManager;
        this.callback = callback;
        this.playbackState = playbackState;
    }

    /**
     * Evalúa si el progreso actual justifica una escritura en almacenamiento según el delta mínimo.
     */
    public boolean shouldPersistProgress(long currentMs) {
        if (currentMs <= 0) return false;
        if (lastSavedPlaybackPositionMs < 0) return true;
        return Math.abs(currentMs - lastSavedPlaybackPositionMs) >= MIN_PROGRESS_DELTA_MS;
    }

    /**
     * Resetea el tracking del último progreso guardado (ej. al reiniciar desde el principio).
     */
    public void resetPlaybackPosition() {
        lastSavedPlaybackPositionMs = -1L;
    }

    /**
     * Guarda el progreso en milisegundos para el episodio actual.
     */
    public void saveProgressMs(long progressMs) {
        AnimeItem animeItem = callback.getAnimeItem();
        saveProgressMsForUrl(progressMs, animeItem != null ? animeItem.getDetailUrl() : null);
    }

    /**
     * Guarda el progreso en SharedPreferences, evalúa el puente a historial y encola sync a la nube.
     */
    public void saveProgressMsForUrl(long progressMs, @Nullable String detailUrl) {
        if (progressMs < 0) return;
        String cleanDetailUrl = WatchedManager.cleanUrl(detailUrl != null ? detailUrl : "");
        if (cleanDetailUrl.isEmpty()) return;

        boolean saved = EpisodePlaybackStorageHelper.saveProgressMsToPreferences(context, progressMs, cleanDetailUrl);
        if (saved) {
            lastSavedPlaybackPositionMs = progressMs;
            AnimeItem animeItem = callback.getAnimeItem();
            if (shouldBridgeContinueWatchingToHistory(cleanDetailUrl, progressMs)) {
                if (animeItem != null) {
                    callback.onBridgeToHistory(animeItem);
                }
            }
            syncCloudPlaybackProgress(false);
        } else {
            long previousMs = getSavedProgressMsForUrl(cleanDetailUrl);
            if (previousMs > 0L && progressMs == previousMs) {
                lastSavedPlaybackPositionMs = progressMs;
            }
        }
    }

    /**
     * Determina si se debe persistir el episodio en el historial de HomeFragment como puente de ContinueWatching.
     */
    private boolean shouldBridgeContinueWatchingToHistory(@NonNull String cleanDetailUrl, long progressMs) {
        AnimeItem animeItem = callback.getAnimeItem();
        if (animeItem == null || cleanDetailUrl.isEmpty()) return false;
        String currentEpisodeUrl = WatchedManager.cleanUrl(animeItem.getDetailUrl());
        if (!cleanDetailUrl.equals(currentEpisodeUrl)) return false;
        if (progressMs < ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS) return false;

        long now = System.currentTimeMillis();
        boolean sameEpisode = cleanDetailUrl.equals(lastContinueHistoryBridgeUrl);
        long progressDeltaMs = sameEpisode && lastContinueHistoryBridgeProgressMs >= 0L
                ? Math.abs(progressMs - lastContinueHistoryBridgeProgressMs)
                : Long.MAX_VALUE;

        boolean shouldPersist = !sameEpisode
                || lastContinueHistoryBridgeAtMs <= 0L
                || progressDeltaMs >= CONTINUE_HISTORY_BRIDGE_MIN_PROGRESS_DELTA_MS
                || (now - lastContinueHistoryBridgeAtMs) >= CONTINUE_HISTORY_BRIDGE_MIN_INTERVAL_MS;

        if (shouldPersist) {
            lastContinueHistoryBridgeUrl = cleanDetailUrl;
            lastContinueHistoryBridgeProgressMs = progressMs;
            lastContinueHistoryBridgeAtMs = now;
            return true;
        }
        return false;
    }

    /**
     * Obtiene el progreso guardado para el episodio actual.
     */
    public long getSavedProgressMs() {
        AnimeItem animeItem = callback.getAnimeItem();
        if (animeItem == null || animeItem.getDetailUrl() == null) return 0L;
        return getSavedProgressMsForUrl(animeItem.getDetailUrl());
    }

    /**
     * Obtiene el progreso guardado para una URL de episodio específica.
     */
    public long getSavedProgressMsForUrl(@Nullable String episodeUrl) {
        return EpisodePlaybackStorageHelper.getSavedProgressMsForUrl(
                context,
                episodeUrl,
                callback.isReplayFromStartRequested(),
                callback.getAnimeItem(),
                localPersistenceManager
        );
    }

    /**
     * Limpia el progreso guardado para una URL dada y fuerza sync en la nube.
     */
    public void clearProgressForUrl(@Nullable String detailUrl) {
        if (detailUrl == null || detailUrl.trim().isEmpty()) return;
        EpisodePlaybackStorageHelper.clearProgressForUrl(context, detailUrl);
        syncCloudPlaybackProgress(true);
    }

    /**
     * Guarda una instantánea de progreso inmediato (pausa, cambio de servidor, stop).
     */
    public void saveCurrentProgressSnapshot() {
        AnimeItem animeItem = callback.getAnimeItem();
        if (animeItem == null) return;
        final String episodeUrl = animeItem.getDetailUrl();
        if (callback.isExoPlayerActive()) {
            try {
                long current = callback.getExoPosition();
                if (current > 0) saveProgressMsForUrl(current, episodeUrl);
            } catch (Exception ignored) {}
        } else if (callback.isWebPlayerActive()) {
            float webCurrentSec = callback.getWebCurrentTimeSec();
            if (webCurrentSec > 0f) {
                saveProgressMsForUrl((long) (webCurrentSec * 1000f), episodeUrl);
            }
            callback.onSaveWebViewProgress(episodeUrl);
        }
        // Guardar también en LocalPersistenceManager unificado y forzar encolado para sync cloud en eventos de snapshot
        saveProgressToLocalPersistence(episodeUrl, true);
    }

    /**
     * Persistencia unificada en Room (WatchHistoryEntity y ContinueWatchingEntity)
     * ejecutada asíncronamente en el executor de LocalPersistenceManager.
     */
    public void saveProgressToLocalPersistence(@Nullable String episodeUrl) {
        saveProgressToLocalPersistence(episodeUrl, false);
    }

    public void saveProgressToLocalPersistence(@Nullable String episodeUrl, boolean forceCloudSync) {
        if (!callback.isManagersInitialized() || episodeUrl == null) return;
        AnimeItem animeItem = callback.getAnimeItem();
        if (animeItem == null) return;
        try {
            long progressMs = getSavedProgressMsForUrl(episodeUrl);
            if (progressMs > 0) {
                String cleanEpisodeUrl = WatchedManager.cleanUrl(episodeUrl);
                String animeBaseUrl = EpisodeUrlHelper.getAnimeBaseUrl(cleanEpisodeUrl);
                String canonicalId = CanonicalAnimeUtil.getCanonicalAnimeId(
                        animeItem.getTitulo(), cleanEpisodeUrl);
                String animeId = !canonicalId.isEmpty() ? canonicalId
                        : LocalPersistenceManager.normalizeUrlToId(animeBaseUrl);
                boolean legacyWatched = WatchedManager.isWatched(context, cleanEpisodeUrl);

                int currentEpisodeNumber = callback.getCurrentEpisodeNumber();

                WatchHistoryEntity historyEntity = new WatchHistoryEntity(
                        animeId,
                        animeItem.getTitulo(),
                        animeItem.getImagenUrl(),
                        animeBaseUrl,
                        animeItem.getFuente()
                );
                historyEntity.setProgressMs(progressMs);
                historyEntity.setEpisodeNumber(currentEpisodeNumber);
                historyEntity.setLastEpisodeUrl(cleanEpisodeUrl);
                historyEntity.setLastEpisodeNumber(currentEpisodeNumber);
                historyEntity.setWatchedAt(System.currentTimeMillis());

                ContinueWatchingEntity cwEntity = new ContinueWatchingEntity(
                        animeId,
                        animeItem.getTitulo(),
                        animeItem.getImagenUrl(),
                        cleanEpisodeUrl,
                        animeItem.getFuente()
                );
                cwEntity.setEpisodeUrl(cleanEpisodeUrl);
                cwEntity.setEpisodeNumber(currentEpisodeNumber);
                cwEntity.setProgressMs(progressMs);
                cwEntity.setLastWatchedAt(System.currentTimeMillis());

                long durationMs = callback.getVideoDurationMs();
                if (durationMs <= 0L) {
                    durationMs = ContinueWatchingManager.getSavedDurationMs(context, cleanEpisodeUrl);
                }
                if (durationMs > 0L) {
                    historyEntity.setDurationMs(durationMs);
                    cwEntity.setDurationMs(durationMs);
                    cwEntity.setProgressPercent((int) Math.min(100L, (progressMs * 100L) / durationMs));
                    ContinueWatchingManager.saveDurationMs(context, cleanEpisodeUrl, durationMs);
                }
                if (animeItem.isNewEpisode()) {
                    cwEntity.setHasNewEpisode(true);
                }

                if (localPersistenceManager != null) {
                    localPersistenceManager.executeAsync(() -> {
                        boolean alreadyWatched = legacyWatched
                                || localPersistenceManager.isEpisodeWatched(cleanEpisodeUrl);
                        localPersistenceManager.saveProgress(historyEntity, forceCloudSync);
                        if (alreadyWatched) {
                            localPersistenceManager.removeContinueWatching(animeId);
                        } else {
                            localPersistenceManager.saveContinueWatching(cwEntity, forceCloudSync);
                        }
                        syncCloudPlaybackProgress(forceCloudSync);
                    });
                }

                Log.d(TAG, "Progress snapshot queued for Room: " + cleanEpisodeUrl + " ms=" + progressMs + " forceCloud=" + forceCloudSync);
            }
        } catch (Exception e) {
            Log.w(TAG, "Error saving progress to LocalPersistenceManager: " + e.getMessage());
        }
    }

    /**
     * Inicia el bucle de auto-guardado periódico de progreso.
     */
    public void startProgressAutoSave(long autoSaveIntervalMs) {
        stopProgressAutoSave();
        progressSaver = new Runnable() {
            @Override
            public void run() {
                if (playbackState.isPlaying()) {
                    AnimeItem animeItem = callback.getAnimeItem();
                    String episodeUrl = animeItem != null ? animeItem.getDetailUrl() : null;
                    if (callback.isWebPlayerActive()) {
                        float webCurrentSec = callback.getWebCurrentTimeSec();
                        long currentMs = (long) (webCurrentSec * 1000f);
                        if (shouldPersistProgress(currentMs)) {
                            saveProgressMsForUrl(currentMs, episodeUrl);
                            saveProgressToLocalPersistence(episodeUrl);
                        } else if (!callback.isWebJsEvalInFlight() && (System.currentTimeMillis() - callback.getLastWebPlaybackProgressAt()) >= WEB_PROGRESS_SAVE_MIN_INTERVAL_MS) {
                            callback.onSaveWebViewProgress(episodeUrl);
                        }
                    } else if (callback.isExoPlayerActive()) {
                        long pos = callback.getExoPosition();
                        if (shouldPersistProgress(pos)) {
                            saveProgressMs(pos);
                            saveProgressToLocalPersistence(episodeUrl);
                        }
                    }

                    // Validar progreso para Episodio Anterior (5%)
                    long dur = callback.isExoPlayerActive() ? callback.getExoDuration() : (long) (callback.getWebDurationSec() * 1000f);
                    long cur = callback.isExoPlayerActive() ? callback.getExoPosition() : (long) (callback.getWebCurrentTimeSec() * 1000f);
                    if (dur > 0 && cur > 0) {
                        float pct = (float) cur / dur;
                        if (pct >= 0.05f) {
                            callback.onThreshold5PercentReached();
                        }
                    }
                }
                progressSaveHandler.postDelayed(this, autoSaveIntervalMs);
            }
        };
        progressSaveHandler.postDelayed(progressSaver, autoSaveIntervalMs);
    }

    /**
     * Detiene el bucle de auto-guardado.
     */
    public void stopProgressAutoSave() {
        if (progressSaver != null) {
            progressSaveHandler.removeCallbacks(progressSaver);
        }
    }

    /**
     * Dispara la sincronización en la nube throttled con SyncEngine.
     */
    public void syncCloudPlaybackProgress(boolean force) {
        long now = System.currentTimeMillis();
        long minInterval = force ? 2000L : CLOUD_PROGRESS_SYNC_MIN_INTERVAL_MS;
        if ((now - lastCloudProgressSyncAt) < minInterval) return;
        lastCloudProgressSyncAt = now;
        if (!cloudSyncInFlight.compareAndSet(false, true)) return;
        try {
            cloudSyncExecutor.execute(() -> {
                try {
                    SyncEngine.getInstance(context).processQueue();
                } catch (Exception e) {
                    Log.d(TAG, "Cloud sync skipped: " + e.getMessage());
                } finally {
                    cloudSyncInFlight.set(false);
                }
            });
        } catch (Exception e) {
            cloudSyncInFlight.set(false);
            Log.w(TAG, "Failed to submit cloud sync task: " + e.getMessage());
        }
    }

    /**
     * Persiste el progreso final al cerrar o retroceder de la actividad y finaliza.
     */
    public void persistProgressAndFinish() {
        AnimeItem animeItem = callback.getAnimeItem();
        boolean episodeMarkedWatched = callback.isEpisodeMarkedWatched();

        if (callback.isExoPlayerActive()) {
            try {
                long pos = callback.getExoPosition();
                long durationMs = callback.getExoDuration();
                if (!episodeMarkedWatched && durationMs > 0
                        && durationMs != C.TIME_UNSET
                        && (durationMs - pos) <= 100_000L) {
                    callback.onMarkEpisodeWatched();
                }
                saveProgressMs(pos);
            } catch (Exception ignored) {}
            syncCloudPlaybackProgress(true);
        }

        if (callback.isWebPlayerActive() && !callback.isActivityFinishingOrDestroyed()) {
            final String episodeUrl = animeItem != null ? animeItem.getDetailUrl() : null;
            float webCurrentSec = callback.getWebCurrentTimeSec();
            if (webCurrentSec > 0f) {
                saveProgressMsForUrl((long) (webCurrentSec * 1000f), episodeUrl);
            }
            final AtomicBoolean finishedCalled = new AtomicBoolean(false);
            Runnable fallbackFinish = () -> {
                if (finishedCalled.compareAndSet(false, true) && !callback.isActivityFinishingOrDestroyed()) {
                    syncCloudPlaybackProgress(true);
                    callback.finishActivity();
                }
            };
            mainHandler.postDelayed(fallbackFinish, 350L);
            callback.evaluateWebJavascript(WebPlayerScriptProvider.SCRIPT_GET_VIDEO_PROGRESS_SNAPSHOT,
                    value -> {
                        mainHandler.removeCallbacks(fallbackFinish);
                        if (!finishedCalled.compareAndSet(false, true) || callback.isActivityFinishingOrDestroyed()) return;
                        try {
                            if (value != null && !"null".equals(value)) {
                                String clean = value.replace("\"", "");
                                String[] parts = clean.split(",");
                                long ms = parts.length > 0 ? Long.parseLong(parts[0]) : 0L;
                                long durationMs = parts.length > 1 ? Long.parseLong(parts[1]) : 0L;
                                boolean ended = parts.length > 2 && "1".equals(parts[2]);
                                if (!callback.isEpisodeMarkedWatched() && (ended
                                        || (durationMs > 0 && (durationMs - ms) <= 100_000L))) {
                                    callback.onMarkEpisodeWatched();
                                }
                                if (ms > 0) saveProgressMsForUrl(ms, episodeUrl);
                            }
                        } catch (Exception ignored) {}
                        syncCloudPlaybackProgress(true);
                        callback.finishActivity();
                    });
            return;
        }

        syncCloudPlaybackProgress(true);
        callback.finishActivity();
    }

    /**
     * Libera handlers y cierra el executor de sincronización en la nube.
     */
    public void release() {
        stopProgressAutoSave();
        mainHandler.removeCallbacksAndMessages(null);
        try {
            cloudSyncExecutor.shutdown();
        } catch (Exception e) {
            Log.w(TAG, "Error shutting down cloudSyncExecutor: " + e.getMessage());
        }
    }
}
