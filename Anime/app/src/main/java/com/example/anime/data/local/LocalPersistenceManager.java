package com.example.anime.data.local;

import android.content.Context;

import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.remote.FirestoreService;
import com.example.anime.data.sync.SyncManager;

import java.util.List;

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
    private static volatile LocalPersistenceManager INSTANCE;

    private final AppDatabase database;
    private final Context context;

    private LocalPersistenceManager(Context context) {
        this.context = context.getApplicationContext();
        this.database = AppDatabase.getInstance(context);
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
        database.favoriteAnimeDao().insert(entity);
        SyncManager.getInstance(context).enqueueFavoriteSync(
                FirestoreService.BatchType.SET, entity);
    }

    public void removeFavorite(String animeId) {
        database.favoriteAnimeDao().deleteById(animeId);
        SyncManager.getInstance(context).enqueueFavoriteSync(
                FirestoreService.BatchType.DELETE, animeId);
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
        WatchHistoryEntity existing = database.watchHistoryDao().getById(entity.getAnimeId());
        if (existing != null) {
            database.watchHistoryDao().update(entity);
        } else {
            database.watchHistoryDao().insert(entity);
        }
        SyncManager.getInstance(context).enqueueWatchHistorySync(entity);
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
        SyncManager.getInstance(context).enqueueClearCollection(
                WatchHistoryEntity.class.getSimpleName());
    }

    // ============================================================
    // CONTINUAR VIENDO
    // ============================================================

    public void saveContinueWatching(ContinueWatchingEntity entity) {
        ContinueWatchingEntity existing = database.continueWatchingDao().getById(entity.getAnimeId());
        if (existing != null) {
            database.continueWatchingDao().update(entity);
        } else {
            database.continueWatchingDao().insert(entity);
        }
        SyncManager.getInstance(context).enqueueContinueWatchingSync(entity);
    }

    public void removeContinueWatching(String animeId) {
        database.continueWatchingDao().deleteById(animeId);
        SyncManager.getInstance(context).enqueueContinueWatchingDelete(animeId);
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
            database.watchedEpisodeDao().insert(entity);
            SyncManager.getInstance(context).enqueueWatchedEpisodeSync(
                    FirestoreService.BatchType.SET, entity);
        }
    }

    public boolean isEpisodeWatched(String episodeUrl) {
        return database.watchedEpisodeDao().isWatched(episodeUrl);
    }

    public void unmarkEpisodeWatched(String episodeUrl) {
        database.watchedEpisodeDao().deleteByUrl(episodeUrl);
        SyncManager.getInstance(context).enqueueWatchedEpisodeSync(
                FirestoreService.BatchType.DELETE, episodeUrl);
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
        SyncManager.getInstance(context).enqueueMarkCompleted(animeId);
    }

    public boolean isAnimeCompleted(String animeId) {
        WatchHistoryEntity entry = database.watchHistoryDao().getById(animeId);
        return entry != null && entry.isCompleted();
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
}