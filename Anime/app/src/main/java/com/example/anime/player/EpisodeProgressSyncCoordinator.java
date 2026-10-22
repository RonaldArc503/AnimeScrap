package com.example.anime.player;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;

import com.example.anime.ContinueWatchingManager;
import com.example.anime.WatchedManager;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.models.AnimeItem;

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

        boolean isReplayFromStartRequested();

        boolean isEpisodeMarkedWatched();

        void onBridgeToHistory(@NonNull AnimeItem item);

        void onThreshold5PercentReached();

        void onMarkEpisodeWatched();

        boolean isActivityFinishingOrDestroyed();

        void finishActivity();
    }

    private final EpisodePlaybackStorageHelper.ProgressStore store;
    private final EpisodeProgressPlaybackSource playback;
    private final java.util.function.LongSupplier clock;
    private final java.util.function.BiConsumer<Integer, String> trace;
    private volatile boolean released;
    private String lastSavedEpisodeUrl = "";
    private final SyncCallback callback;
    private final EpisodePlaybackState playbackState;

    private final EpisodePlayerScheduler mainHandler;
    private final EpisodePlayerScheduler progressSaveHandler;
    @Nullable
    private Runnable progressSaver;

    private final ExecutorService cloudSyncExecutor;
    private final AtomicBoolean cloudSyncInFlight = new AtomicBoolean(false);
    private long lastCloudProgressSyncAt = 0L;

    private long lastSavedPlaybackPositionMs = -1L;
    private long lastContinueHistoryBridgeAtMs = 0L;
    private long lastContinueHistoryBridgeProgressMs = -1L;
    private String lastContinueHistoryBridgeUrl = "";

    public EpisodeProgressSyncCoordinator(Context context, LocalPersistenceManager localPersistenceManager,
            SyncCallback callback, EpisodePlaybackState playbackState, EpisodeProgressPlaybackSource playback) {
        this(new EpisodePlaybackStorageHelper.AndroidProgressStore(context, localPersistenceManager), callback,
                playbackState, playback, EpisodePlayerScheduler.mainThread(), EpisodePlayerScheduler.mainThread(),
                Executors.newSingleThreadExecutor(), System::currentTimeMillis,
                (level, message) -> Log.println(level, TAG, message));
    }

    EpisodeProgressSyncCoordinator(EpisodePlaybackStorageHelper.ProgressStore store, SyncCallback callback,
            EpisodePlaybackState playbackState, EpisodeProgressPlaybackSource playback,
            EpisodePlayerScheduler main, EpisodePlayerScheduler saves, ExecutorService cloud,
            java.util.function.LongSupplier clock, java.util.function.BiConsumer<Integer, String> trace) {
        this.store = store;
        this.callback = callback;
        this.playbackState = playbackState;
        this.playback = playback;
        this.mainHandler = main;
        this.progressSaveHandler = saves;
        this.cloudSyncExecutor = cloud;
        this.clock = clock;
        this.trace = trace;
    }

    private EpisodeProgressSnapshot captureEpisode() {
        AnimeItem item = callback.getAnimeItem();
        if (item == null) return null;
        long durationMs = 0L;
        try { durationMs = playback.getVideoDurationMs(); }
        catch (Exception error) { trace.accept(Log.WARN, "Could not capture playback duration: " + error.getMessage()); }
        return new EpisodeProgressSnapshot(item, callback.getCurrentEpisodeNumber(),
                durationMs, callback.isReplayFromStartRequested());
    }

    private boolean isCurrent(EpisodeProgressSnapshot snapshot) {
        AnimeItem item = callback.getAnimeItem();
        return !released && snapshot != null && item != null
                && WatchedManager.cleanUrl(snapshot.url).equals(WatchedManager.cleanUrl(item.getDetailUrl()));
    }

    /**
     * Evalúa si el progreso actual justifica una escritura en almacenamiento según el delta mínimo.
     */
    public boolean shouldPersistProgress(long currentMs) {
        if (released) return false;
        if (currentMs <= 0) return false;
        AnimeItem item = callback.getAnimeItem();
        String url = WatchedManager.cleanUrl(item != null ? item.getDetailUrl() : null);
        if (!url.equals(lastSavedEpisodeUrl) || lastSavedPlaybackPositionMs < 0) return true;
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
        if (released) return;
        saveProgressForEpisode(progressMs, detailUrl, captureEpisode());
    }

    private void saveProgressForEpisode(long progressMs, String detailUrl, EpisodeProgressSnapshot snapshot) {
        if (released || progressMs < 0) return;
        String cleanDetailUrl = WatchedManager.cleanUrl(detailUrl != null ? detailUrl : "");
        if (cleanDetailUrl.isEmpty()) return;
        boolean saved = store.write(progressMs, cleanDetailUrl);
        if (saved) {
            lastSavedPlaybackPositionMs = progressMs;
            lastSavedEpisodeUrl = cleanDetailUrl;
            if (snapshot != null && isCurrent(snapshot) && shouldBridgeContinueWatchingToHistory(cleanDetailUrl, progressMs)) {
                callback.onBridgeToHistory(callback.getAnimeItem());
            }
            syncCloudPlaybackProgress(false);
        } else {
            long previousMs = store.read(cleanDetailUrl, snapshot != null && snapshot.replayFromStart,
                    snapshot != null ? snapshot.toAnimeItem() : null);
            if (previousMs > 0L && progressMs == previousMs) {
                lastSavedPlaybackPositionMs = progressMs;
                lastSavedEpisodeUrl = cleanDetailUrl;
            }
        }
    }

    /**
     * Determina si se debe persistir el episodio en el historial de HomeFragment como puente de ContinueWatching.
     */
    private boolean shouldBridgeContinueWatchingToHistory(@NonNull String cleanDetailUrl, long progressMs) {
        if (callback.isEpisodeMarkedWatched()) return false;
        AnimeItem animeItem = callback.getAnimeItem();
        if (animeItem == null || cleanDetailUrl.isEmpty()) return false;
        String currentEpisodeUrl = WatchedManager.cleanUrl(animeItem.getDetailUrl());
        if (!cleanDetailUrl.equals(currentEpisodeUrl)) return false;
        if (progressMs < ContinueWatchingManager.MIN_CONTINUE_PROGRESS_MS) return false;

        long now = clock.getAsLong();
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
        return store.read(episodeUrl, callback.isReplayFromStartRequested(), callback.getAnimeItem());
    }

    /**
     * Limpia el progreso guardado para una URL dada y fuerza sync en la nube.
     */
    public void clearProgressForUrl(@Nullable String detailUrl) {
        if (released) return;
        if (detailUrl == null || detailUrl.trim().isEmpty()) return;
        store.clear(detailUrl);
        syncCloudPlaybackProgress(true);
    }

    /**
     * Guarda una instantánea de progreso inmediato (pausa, cambio de servidor, stop).
     */
    public void saveCurrentProgressSnapshot() {
        if (released) return;
        final EpisodeProgressSnapshot snapshot = captureEpisode();
        if (snapshot == null) return;
        final String episodeUrl = snapshot.url;
        if (playback.isExoPlayerActive()) {
            try {
                long current = playback.getExoPosition();
                if (current > 0) saveProgressForEpisode(current, episodeUrl, snapshot);
            } catch (Exception ignored) {}
        } else if (playback.isWebPlayerActive()) {
            float webCurrentSec = playback.getWebCurrentTimeSec();
            if (webCurrentSec > 0f) {
                saveProgressForEpisode((long) (webCurrentSec * 1000f), episodeUrl, snapshot);
            }
            playback.saveWebProgress(episodeUrl);
        }
        // Guardar también en LocalPersistenceManager unificado y forzar encolado para sync cloud en eventos de snapshot
        persistSnapshot(snapshot, true);
    }

    /**
     * Persistencia unificada en Room (WatchHistoryEntity y ContinueWatchingEntity)
     * ejecutada asíncronamente en el executor de LocalPersistenceManager.
     */
    public void saveProgressToLocalPersistence(@Nullable String episodeUrl) {
        saveProgressToLocalPersistence(episodeUrl, false);
    }

    public void saveProgressToLocalPersistence(@Nullable String episodeUrl, boolean forceCloudSync) {
        if (released) return;
        EpisodeProgressSnapshot snapshot = captureEpisode();
        if (snapshot == null || !WatchedManager.cleanUrl(snapshot.url).equals(WatchedManager.cleanUrl(episodeUrl))) return;
        persistSnapshot(snapshot, forceCloudSync);
    }

    private void persistSnapshot(EpisodeProgressSnapshot snapshot, boolean forceCloudSync) {
        if (released || snapshot == null || !callback.isManagersInitialized() || snapshot.url == null) return;
        try {
            long progressMs = store.read(snapshot.url, snapshot.replayFromStart, snapshot.toAnimeItem());
            if (progressMs > 0) {
                store.enqueue(snapshot, progressMs, forceCloudSync, () -> syncCloudPlaybackProgress(forceCloudSync));
                trace.accept(Log.DEBUG, "Progress snapshot queued for Room: " + snapshot.url + " ms=" + progressMs + " forceCloud=" + forceCloudSync);
            }
        } catch (Exception e) {
            trace.accept(Log.WARN, "Error saving progress to LocalPersistenceManager: " + e.getMessage());
        }
    }

    /**
     * Inicia el bucle de auto-guardado periódico de progreso.
     */
    public void startProgressAutoSave(long autoSaveIntervalMs) {
        if (released) return;
        stopProgressAutoSave();
        progressSaver = new Runnable() {
            @Override
            public void run() {
                if (released || progressSaver != this) return;
                if (playbackState.isPlaying()) {
                    EpisodeProgressSnapshot snapshot = captureEpisode();
                    String episodeUrl = snapshot != null ? snapshot.url : null;
                    if (playback.isWebPlayerActive()) {
                        float webCurrentSec = playback.getWebCurrentTimeSec();
                        long currentMs = (long) (webCurrentSec * 1000f);
                        if (shouldPersistProgress(currentMs)) {
                            saveProgressForEpisode(currentMs, episodeUrl, snapshot);
                            persistSnapshot(snapshot, false);
                        } else if (!playback.isWebJsEvalInFlight() && (clock.getAsLong() - playback.getLastWebPlaybackProgressAt()) >= WEB_PROGRESS_SAVE_MIN_INTERVAL_MS) {
                            playback.saveWebProgress(episodeUrl);
                        }
                    } else if (playback.isExoPlayerActive()) {
                        long pos = playback.getExoPosition();
                        if (shouldPersistProgress(pos)) {
                            saveProgressForEpisode(pos, episodeUrl, snapshot);
                            persistSnapshot(snapshot, false);
                        }
                    }

                    // Validar progreso para Episodio Anterior (5%)
                    long dur = playback.isExoPlayerActive() ? playback.getExoDuration() : (long) (playback.getWebDurationSec() * 1000f);
                    long cur = playback.isExoPlayerActive() ? playback.getExoPosition() : (long) (playback.getWebCurrentTimeSec() * 1000f);
                    if (dur > 0 && cur > 0) {
                        float pct = (float) cur / dur;
                        if (pct >= 0.05f) {
                            callback.onThreshold5PercentReached();
                        }
                    }
                }
                if (!released && progressSaver == this) progressSaveHandler.postDelayed(this, autoSaveIntervalMs);
            }
        };
        progressSaveHandler.postDelayed(progressSaver, autoSaveIntervalMs);
    }

    /**
     * Detiene el bucle de auto-guardado.
     */
    public void stopProgressAutoSave() {
        if (progressSaver != null) {
            progressSaveHandler.remove(progressSaver);
            progressSaver = null;
        }
    }

    /**
     * Dispara la sincronización en la nube throttled con SyncEngine.
     */
    public void syncCloudPlaybackProgress(boolean force) {
        if (released) return;
        long now = clock.getAsLong();
        long minInterval = force ? 2000L : CLOUD_PROGRESS_SYNC_MIN_INTERVAL_MS;
        if ((now - lastCloudProgressSyncAt) < minInterval) return;
        lastCloudProgressSyncAt = now;
        if (!cloudSyncInFlight.compareAndSet(false, true)) return;
        try {
            cloudSyncExecutor.execute(() -> {
                try {
                    store.sync();
                } catch (Exception e) {
                    trace.accept(Log.DEBUG, "Cloud sync skipped: " + e.getMessage());
                } finally {
                    cloudSyncInFlight.set(false);
                }
            });
        } catch (Exception e) {
            cloudSyncInFlight.set(false);
            trace.accept(Log.WARN, "Failed to submit cloud sync task: " + e.getMessage());
        }
    }

    /**
     * Persiste el progreso final al cerrar o retroceder de la actividad y finaliza.
     */
    public void persistProgressAndFinish() {
        if (released) return;
        EpisodeProgressSnapshot exitSnapshot = captureEpisode();
        boolean episodeMarkedWatched = callback.isEpisodeMarkedWatched();

        if (playback.isExoPlayerActive()) {
            try {
                long pos = playback.getExoPosition();
                long durationMs = playback.getExoDuration();
                if (!episodeMarkedWatched && durationMs > 0
                        && durationMs != C.TIME_UNSET
                        && (durationMs - pos) <= 100_000L) {
                    callback.onMarkEpisodeWatched();
                }
                saveProgressForEpisode(pos, exitSnapshot != null ? exitSnapshot.url : null, exitSnapshot);
            } catch (Exception ignored) {}
            syncCloudPlaybackProgress(true);
        }

        if (playback.isWebPlayerActive() && !callback.isActivityFinishingOrDestroyed()) {
            final EpisodeProgressSnapshot snapshot = exitSnapshot;
            if (snapshot == null) {
                callback.finishActivity();
                return;
            }
            final long generation = playback.generation();
            final String episodeUrl = snapshot != null ? snapshot.url : null;
            float webCurrentSec = playback.getWebCurrentTimeSec();
            if (webCurrentSec > 0f) {
                saveProgressForEpisode((long) (webCurrentSec * 1000f), episodeUrl, snapshot);
            }
            final AtomicBoolean finishedCalled = new AtomicBoolean(false);
            Runnable fallbackFinish = () -> {
                if (isCurrent(snapshot) && generation == playback.generation()
                        && finishedCalled.compareAndSet(false, true) && !callback.isActivityFinishingOrDestroyed()) {
                    syncCloudPlaybackProgress(true);
                    callback.finishActivity();
                }
            };
            mainHandler.postDelayed(fallbackFinish, 350L);
            playback.evaluate(WebPlayerScriptProvider.SCRIPT_GET_VIDEO_PROGRESS_SNAPSHOT,
                    value -> {
                        mainHandler.remove(fallbackFinish);
                        if (!isCurrent(snapshot) || generation != playback.generation()
                                || !finishedCalled.compareAndSet(false, true) || callback.isActivityFinishingOrDestroyed()) return;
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
                                if (ms > 0) saveProgressForEpisode(ms, episodeUrl, snapshot);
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
        released = true;
        stopProgressAutoSave();
        mainHandler.clear();
        progressSaveHandler.clear();
        try {
            cloudSyncExecutor.shutdown();
        } catch (Exception e) {
            trace.accept(Log.WARN, "Error shutting down cloudSyncExecutor: " + e.getMessage());
        }
    }
}
