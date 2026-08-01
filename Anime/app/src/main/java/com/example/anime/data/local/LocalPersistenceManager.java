package com.example.anime.data.local;

import android.content.Context;
import android.util.Log;

import com.example.anime.WatchedManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.remote.FirestoreService;
import com.example.anime.data.sync.SyncEngine;
import com.example.anime.data.sync.SyncOperation;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fachada unificada para toda la persistencia local a través de Room.
 * Reemplaza gradualmente a FavoritesManager, WatchedManager, 
 * WatchedHistoryManager, CompletedManager, ProgressManager,
 * ContinueWatchingManager, PositionRestorer y WatchProgressManager.
 * 
 * Operaciones atómicas: usa transacciones de Room.
 * Sync cloud: delega en SyncManager.
 */
public class LocalPersistenceManager {

    private static final String TAG = "LocalPersistenceManager";
    private static final long CONTINUE_SYNC_MIN_INTERVAL_MS = 30_000L;
    private static final long CONTINUE_SYNC_MIN_PROGRESS_DELTA_MS = 15_000L;
    private static volatile LocalPersistenceManager INSTANCE;

    private final AppDatabase database;
    private final Context context;
    private final Map<String, Long> lastContinueSyncAtMs = new ConcurrentHashMap<>();
    private final Map<String, Long> lastContinueSyncProgressMs = new ConcurrentHashMap<>();
    private final Map<String, Integer> lastContinueSyncEpisode = new ConcurrentHashMap<>();
    private SyncEngine syncEngine;

    private LocalPersistenceManager(Context context) {
        this.context = context.getApplicationContext();
        this.database = AppDatabase.getInstance(context);
    }

    private SyncEngine getSyncEngine() {
        if (syncEngine == null) {
            synchronized (this) {
                if (syncEngine == null) {
                    syncEngine = SyncEngine.getInstance(context);
                }
            }
        }
        return syncEngine;
    }

    public static LocalPersistenceManager getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (LocalPersistenceManager.class) {
                if (INSTANCE == null) {
                    INSTANCE = new LocalPersistenceManager(context);
                }
            }
        }
        return INSTANCE;
    }

    public AppDatabase getDatabase() {
        return database;
    }

    // ============================================================
    // FAVORITOS
    // ============================================================

    public void addFavorite(FavoriteAnimeEntity entity) {
        entity.setUpdatedAt(System.currentTimeMillis());
        entity.setVersion(entity.getVersion() + 1);
        database.favoriteAnimeDao().insert(entity);
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_FAVORITE, SyncOperation.ACTION_SET,
                entity.getAnimeId(), null, 0));
    }

    public void removeFavorite(String animeId) {
        database.favoriteAnimeDao().deleteById(animeId);
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_FAVORITE, SyncOperation.ACTION_DELETE,
                animeId, null, 0));
    }

    public boolean isFavorite(String animeId) {
        return database.favoriteAnimeDao().exists(animeId);
    }

    public List<FavoriteAnimeEntity> getFavorites() {
        return database.favoriteAnimeDao().getAll();
    }

    public void replaceAllFavorites(List<FavoriteAnimeEntity> entities) {
        database.runInTransaction(() -> {
            database.favoriteAnimeDao().deleteAll();
            database.favoriteAnimeDao().insertAll(entities);
        });
    }

    // ============================================================
    // HISTORIAL DE REPRODUCCIÓN (WatchHistory + Progress)
    // ============================================================

    /**
     * Guarda o actualiza el progreso de un anime.
     * UNIFICA: ProgressManager.saveProgress(), PositionRestorer.savePosition(),
     * WatchedHistoryManager.addWatchedEpisode()
     */
    public void saveProgress(WatchHistoryEntity entity) {
        entity.setUpdatedAt(System.currentTimeMillis());
        WatchHistoryEntity existing = database.watchHistoryDao().getById(entity.getAnimeId());
        if (existing != null) {
            if (existing.isCompleted() && !entity.isCompleted()) {
                entity.setCompleted(true);
                entity.setCompletedAt(existing.getCompletedAt());
                entity.setProgressPercent(Math.max(existing.getProgressPercent(), entity.getProgressPercent()));
            }
            if (existing.getEpisodeNumber() > entity.getEpisodeNumber()) {
                entity.setEpisodeNumber(existing.getEpisodeNumber());
                entity.setProgressMs(existing.getProgressMs());
                entity.setDurationMs(existing.getDurationMs());
                entity.setProgressPercent(existing.getProgressPercent());
            } else if (existing.getEpisodeNumber() == entity.getEpisodeNumber()) {
                if (entity.getDurationMs() <= 0L) {
                    entity.setDurationMs(existing.getDurationMs());
                } else {
                    entity.setDurationMs(Math.max(existing.getDurationMs(), entity.getDurationMs()));
                }

                if (entity.getProgressPercent() <= 0) {
                    if (entity.getDurationMs() > 0L) {
                        entity.setProgressPercent((int) Math.min(100L,
                                (entity.getProgressMs() * 100L) / entity.getDurationMs()));
                    } else {
                        entity.setProgressPercent(existing.getProgressPercent());
                    }
                }
            }
            entity.setVersion(existing.getVersion() + 1);
            database.watchHistoryDao().update(entity);
        } else {
            entity.setVersion(1);
            database.watchHistoryDao().insert(entity);
        }
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET,
                entity.getAnimeId(), null, 0));
    }

    /**
     * Obtiene el progreso guardado de un anime.
     */
    public WatchHistoryEntity getProgress(String animeId) {
        return database.watchHistoryDao().getById(animeId);
    }

    /**
     * Obtiene progreso en milisegundos de un anime (para reanudar reproducción).
     */
    public long getProgressMs(String animeId) {
        WatchHistoryEntity entry = database.watchHistoryDao().getById(animeId);
        return entry != null ? entry.getProgressMs() : 0L;
    }

    public List<WatchHistoryEntity> getWatchHistory() {
        return database.watchHistoryDao().getAll();
    }

    public List<WatchHistoryEntity> getInProgressWatchHistory() {
        return database.watchHistoryDao().getInProgress();
    }

    public List<WatchHistoryEntity> getCompletedHistory() {
        return database.watchHistoryDao().getCompleted();
    }

    public void clearWatchHistory() {
        database.watchHistoryDao().deleteAll();
    }

    // ============================================================
    // CONTINUAR VIENDO
    // ============================================================

    public void saveContinueWatching(ContinueWatchingEntity entity) {
        if (entity == null) return;
        String cleanEpisodeUrl = WatchedManager.cleanUrl(entity.getEpisodeUrl());
        if (cleanEpisodeUrl.isEmpty()) {
            cleanEpisodeUrl = WatchedManager.cleanUrl(entity.getDetailUrl());
            if (!cleanEpisodeUrl.isEmpty()) {
                entity.setEpisodeUrl(cleanEpisodeUrl);
            }
        }

        if (!cleanEpisodeUrl.isEmpty()
                && (WatchedManager.isWatched(context, cleanEpisodeUrl) || isEpisodeWatched(cleanEpisodeUrl))) {
            if (entity.getAnimeId() != null && !entity.getAnimeId().trim().isEmpty()) {
                database.continueWatchingDao().deleteById(entity.getAnimeId());
                clearContinueSyncState(entity.getAnimeId());
                getSyncEngine().enqueueOperation(new SyncOperation(
                        SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_DELETE,
                        entity.getAnimeId(), null, 0));
            }
            Log.d(TAG, "Skip ContinueWatching save for watched episode: " + cleanEpisodeUrl);
            return;
        }

        long now = System.currentTimeMillis();
        entity.setUpdatedAt(now);
        ContinueWatchingEntity existing = database.continueWatchingDao().getById(entity.getAnimeId());
        WatchHistoryEntity history = database.watchHistoryDao().getById(entity.getAnimeId());
        if (history != null && history.isCompleted()) {
            history.setCompleted(false);
            history.setCompletedAt(0L);
            history.setUpdatedAt(System.currentTimeMillis());
            database.watchHistoryDao().update(history);
            getSyncEngine().enqueueOperation(new SyncOperation(
                    SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET,
                    entity.getAnimeId(), null, 0));
        }
        if (existing != null) {
            boolean existingEpisodeStillPending = existing.getEpisodeNumber() > 0
                    && entity.getEpisodeNumber() > 0
                    && existing.getEpisodeNumber() < entity.getEpisodeNumber()
                    && !WatchedManager.isWatched(context, existing.getEpisodeUrl())
                    && !isEpisodeWatched(existing.getEpisodeUrl());
            if (existingEpisodeStillPending) {
                entity.setEpisodeNumber(existing.getEpisodeNumber());
                entity.setEpisodeUrl(existing.getEpisodeUrl());
                entity.setDetailUrl(existing.getDetailUrl());
                entity.setProgressMs(existing.getProgressMs());
                entity.setDurationMs(existing.getDurationMs());
                entity.setProgressPercent(existing.getProgressPercent());
                entity.setLastWatchedAt(existing.getLastWatchedAt());
            } else if (existing.getEpisodeNumber() == entity.getEpisodeNumber()) {
                if (entity.getDurationMs() <= 0L) {
                    entity.setDurationMs(existing.getDurationMs());
                } else {
                    entity.setDurationMs(Math.max(existing.getDurationMs(), entity.getDurationMs()));
                }

                if (entity.getProgressPercent() <= 0) {
                    if (entity.getDurationMs() > 0L) {
                        entity.setProgressPercent((int) Math.min(100L,
                                (entity.getProgressMs() * 100L) / entity.getDurationMs()));
                    } else {
                        entity.setProgressPercent(existing.getProgressPercent());
                    }
                }
            }
            // Preservar hasNewEpisode: si el existing o el nuevo lo tienen true, mantener true
            if (existing.isHasNewEpisode()) {
                entity.setHasNewEpisode(true);
            }
            entity.setVersion(existing.getVersion() + 1);
            database.continueWatchingDao().update(entity);
        } else {
            entity.setVersion(1);
            database.continueWatchingDao().insert(entity);
        }

        if (shouldEnqueueContinueSync(entity, existing, now)) {
            getSyncEngine().enqueueOperation(new SyncOperation(
                    SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_SET,
                    entity.getAnimeId(), null, 0));
            rememberContinueSyncState(entity, now);
        }
    }

    public void removeContinueWatching(String animeId) {
        database.continueWatchingDao().deleteById(animeId);
        clearContinueSyncState(animeId);
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_DELETE,
                animeId, null, 0));
    }

    public List<ContinueWatchingEntity> getContinueWatching() {
        return database.continueWatchingDao().getAll();
    }

    public ContinueWatchingEntity getContinueWatchingEntry(String animeId) {
        return database.continueWatchingDao().getById(animeId);
    }

    public List<ContinueWatchingEntity> getContinueWatchingWithNewEpisodes() {
        return database.continueWatchingDao().getWithNewEpisodes();
    }

    // ============================================================
    // EPISODIOS VISTOS
    // ============================================================

    public void markEpisodeWatched(WatchedEpisodeEntity entity) {
        if (!database.watchedEpisodeDao().isWatched(entity.getEpisodeUrl())) {
            entity.setUpdatedAt(System.currentTimeMillis());
            entity.setVersion(1);
            database.watchedEpisodeDao().insert(entity);
            getSyncEngine().enqueueOperation(new SyncOperation(
                    SyncOperation.TYPE_WATCHED, SyncOperation.ACTION_SET,
                    entity.getEpisodeUrl(), null, 0));
        }
    }

    public boolean isEpisodeWatched(String episodeUrl) {
        return database.watchedEpisodeDao().isWatched(episodeUrl);
    }

    public void unmarkEpisodeWatched(String episodeUrl) {
        database.watchedEpisodeDao().deleteByUrl(episodeUrl);
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_WATCHED, SyncOperation.ACTION_DELETE,
                episodeUrl, null, 0));
    }

    public List<WatchedEpisodeEntity> getWatchedEpisodes() {
        return database.watchedEpisodeDao().getAll();
    }

    public List<WatchedEpisodeEntity> getWatchedEpisodesForAnime(String animeDetailUrl) {
        return database.watchedEpisodeDao().getByAnime(animeDetailUrl);
    }

    /**
     * Obtiene episodios vistos que NO están sincronizados con la nube.
     * Útil para subir solo los pendientes.
     */
    public List<WatchedEpisodeEntity> getUnsyncedWatchedEpisodes() {
        return database.watchedEpisodeDao().getUnsynced();
    }

    /**
     * Obtiene episodios vistos pendientes de reintento (fallaron hasta 3 veces).
     */
    public List<WatchedEpisodeEntity> getPendingRetryWatchedEpisodes() {
        return database.watchedEpisodeDao().getPendingRetry();
    }

    /**
     * Cuenta cuántos episodios vistos están sin sincronizar.
     */
    public int countUnsyncedWatchedEpisodes() {
        return database.watchedEpisodeDao().countUnsynced();
    }

    public void replaceAllWatchedEpisodes(List<WatchedEpisodeEntity> entities) {
        database.runInTransaction(() -> {
            database.watchedEpisodeDao().deleteAll();
            database.watchedEpisodeDao().insertAll(entities);
        });
    }

    // ============================================================
    // MARCADO COMO COMPLETADO
    // ============================================================

    /**
     * Marca un anime como completado.
     * Reemplaza a CompletedManager.addCompleted()
     */
    public void markAnimeCompleted(String animeId) {
        WatchHistoryEntity entry = database.watchHistoryDao().getById(animeId);
        if (entry != null) {
            entry.markCompleted();
            database.watchHistoryDao().update(entry);
        }
        // Quitar de "Continuar viendo"
        database.continueWatchingDao().deleteById(animeId);
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET,
                animeId, null, 0));
    }

    public void markAnimeCompleted(WatchHistoryEntity completedEntry) {
        if (completedEntry == null || completedEntry.getAnimeId() == null) return;
        WatchHistoryEntity existing = database.watchHistoryDao().getById(completedEntry.getAnimeId());
        if (existing != null) {
            completedEntry.setVersion(existing.getVersion() + 1);
            completedEntry.setProgressMs(Math.max(existing.getProgressMs(), completedEntry.getProgressMs()));
            completedEntry.setDurationMs(Math.max(existing.getDurationMs(), completedEntry.getDurationMs()));
            completedEntry.setEpisodeNumber(Math.max(existing.getEpisodeNumber(), completedEntry.getEpisodeNumber()));
        } else {
            completedEntry.setVersion(1);
        }
        completedEntry.markCompleted();
        completedEntry.setUpdatedAt(System.currentTimeMillis());
        database.watchHistoryDao().insert(completedEntry);
        database.continueWatchingDao().deleteById(completedEntry.getAnimeId());
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET,
                completedEntry.getAnimeId(), null, 0));
        getSyncEngine().enqueueOperation(new SyncOperation(
                SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_DELETE,
                completedEntry.getAnimeId(), null, 0));
    }

    public boolean isAnimeCompleted(String animeId) {
        WatchHistoryEntity entry = database.watchHistoryDao().getById(animeId);
        return entry != null && entry.isCompleted();
    }

    // ============================================================
    // LIMPIAR TODOS LOS DATOS (para cierre de sesión)
    // ============================================================

    /**
     * Elimina todos los datos de usuario en Room (favoritos, historial,
     * continuar viendo, episodios vistos, cola de sync).
     * Se ejecuta en una transacción atómica.
     */
    public void clearAllUserData() {
        try {
            getSyncEngine().flushAndSync(30_000L);
        } catch (Exception e) {
            Log.w(TAG, "Error flushing sync before clear: " + e.getMessage());
        }
        database.runInTransaction(() -> {
            database.favoriteAnimeDao().deleteAll();
            database.watchHistoryDao().deleteAll();
            database.continueWatchingDao().deleteAll();
            database.watchedEpisodeDao().deleteAll();
            database.syncQueue().clear();
        });
        Log.d(TAG, "All user data cleared after flush");
    }

    // ============================================================
    // TRANSACCIONES ATÓMICAS (para sync masivo)
    // ============================================================

    public void executeInTransaction(Runnable transaction) {
        database.runInTransaction(transaction);
    }

    /**
     * Normaliza una URL para usarla como ID (consistente con FirestoreService).
     */
    public static String normalizeUrlToId(String url) {
        return FirestoreService.normalizeUrlToId(url);
    }

    private boolean shouldEnqueueContinueSync(ContinueWatchingEntity entity,
                                              ContinueWatchingEntity previous,
                                              long now) {
        if (entity == null) return false;
        String animeId = entity.getAnimeId();
        if (animeId == null || animeId.trim().isEmpty()) return true;

        if (previous == null) return true;

        if (previous.getEpisodeNumber() != entity.getEpisodeNumber()) return true;
        if (!sameNormalizedEpisodeUrl(previous.getEpisodeUrl(), entity.getEpisodeUrl())) return true;
        if (previous.isHasNewEpisode() != entity.isHasNewEpisode()) return true;

        Long lastAt = lastContinueSyncAtMs.get(animeId);
        Long lastProgress = lastContinueSyncProgressMs.get(animeId);
        Integer lastEpisode = lastContinueSyncEpisode.get(animeId);

        if (lastAt == null || lastProgress == null || lastEpisode == null) return true;
        if (lastEpisode != entity.getEpisodeNumber()) return true;

        long progressDelta = Math.abs(entity.getProgressMs() - lastProgress);
        if (progressDelta >= CONTINUE_SYNC_MIN_PROGRESS_DELTA_MS) return true;

        return (now - lastAt) >= CONTINUE_SYNC_MIN_INTERVAL_MS;
    }

    private void rememberContinueSyncState(ContinueWatchingEntity entity, long now) {
        String animeId = entity != null ? entity.getAnimeId() : null;
        if (animeId == null || animeId.trim().isEmpty()) return;
        lastContinueSyncAtMs.put(animeId, now);
        lastContinueSyncProgressMs.put(animeId, entity.getProgressMs());
        lastContinueSyncEpisode.put(animeId, entity.getEpisodeNumber());
    }

    private void clearContinueSyncState(String animeId) {
        if (animeId == null || animeId.trim().isEmpty()) return;
        lastContinueSyncAtMs.remove(animeId);
        lastContinueSyncProgressMs.remove(animeId);
        lastContinueSyncEpisode.remove(animeId);
    }

    private boolean sameNormalizedEpisodeUrl(String left, String right) {
        String a = WatchedManager.cleanUrl(left);
        String b = WatchedManager.cleanUrl(right);
        return a.equals(b);
    }
}
