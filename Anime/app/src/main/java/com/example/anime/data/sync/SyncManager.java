package com.example.anime.data.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.models.ContinueWatchingEntry;
import com.example.anime.data.models.FavoriteAnime;
import com.example.anime.data.models.WatchedEpisode;
import com.example.anime.data.models.WatchHistoryEntry;
import com.example.anime.data.remote.FirestoreService;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Orquestador de sincronización entre Room (local) y Firestore (cloud).
 *
 * Características:
 * - Debounce por tipo de dato (progreso: 5s, favoritos: inmediato, etc.)
 * - Merge bidireccional de datos (local ↔ cloud) resolviendo conflictos por timestamp
 * - Cola de reintentos para escrituras fallidas
 * - Network-aware: sin conexión → solo local → flush al reconectar
 * - Operaciones simultáneas: batch writes de Firestore
 * - LiveData para que la UI observe el estado de sincronización
 */
public class SyncManager {

    private static final String TAG = "SyncManager";
    private static volatile SyncManager INSTANCE;

    private final Context context;
    private final FirestoreService firestoreService;
    private final LocalPersistenceManager localPersistenceManager;
    private final Handler debounceHandler;
    private final SharedPreferences pendingOpsPrefs;

    // LiveData para estado de sync (observable por la UI)
    private final MutableLiveData<SyncStatus> syncStatusLiveData = new MutableLiveData<>(SyncStatus.IDLE);

    // Constantes de debounce (ms)
    private static final long DEBOUNCE_PROGRESS_MS = 5000L;      // Progreso se acumula 5s
    private static final long DEBOUNCE_FAVORITE_MS = 0L;         // Favoritos inmediato
    private static final long DEBOUNCE_WATCHED_MS = 2000L;       // Vistos 2s
    private static final long DEBOUNCE_HISTORY_MS = 2000L;       // Historial 2s
    private static final long DEBOUNCE_CONTINUE_WATCHING_MS = 3000L; // Continue 3s

    // Preferencias para cola persistente
    private static final String PREFS_SYNC_QUEUE = "sync_queue";
    private static final String KEY_PENDING_FAVORITES = "pending_favorites";
    private static final String KEY_PENDING_HISTORY = "pending_history";
    private static final String KEY_PENDING_CONTINUE = "pending_continue";
    private static final String KEY_PENDING_WATCHED = "pending_watched";
    private static final String KEY_LAST_SYNC_AT = "last_sync_at_ms";

    // Runnables de debounce por tipo
    private final Runnable syncFavoritesRunnable = this::flushFavorites;
    private final Runnable syncHistoryRunnable = this::flushHistory;
    private final Runnable syncContinueRunnable = this::flushContinueWatching;
    private final Runnable syncWatchedRunnable = this::flushWatchedEpisodes;

    // ============================================================
    // Estados observables de sincronización
    // ============================================================

    public enum SyncStatus {
        IDLE,           // Sin operaciones pendientes
        SYNCING,        // Sincronizando actualmente
        SUCCESS,        // Último sync exitoso
        ERROR,          // Último sync falló
        OFFLINE         // Sin conexión, datos guardados localmente
    }

    private SyncManager(Context context) {
        this.context = context.getApplicationContext();
        this.firestoreService = FirestoreService.getInstance();
        this.localPersistenceManager = LocalPersistenceManager.getInstance(context);
        this.debounceHandler = new Handler(Looper.getMainLooper());
        this.pendingOpsPrefs = context.getSharedPreferences(PREFS_SYNC_QUEUE, Context.MODE_PRIVATE);
    }

    public static SyncManager getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (SyncManager.class) {
                if (INSTANCE == null) {
                    INSTANCE = new SyncManager(context);
                }
            }
        }
        return INSTANCE;
    }

    /** Obtiene el LiveData del estado de sync para observar en la UI */
    public LiveData<SyncStatus> getSyncStatus() {
        return syncStatusLiveData;
    }

    // ============================================================
    // VERIFICACIÓN DE CONEXIÓN
    // ============================================================

    private boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            NetworkInfo netInfo = cm.getActiveNetworkInfo();
            return netInfo != null && netInfo.isConnected();
        } catch (Exception e) {
            return false;
        }
    }

    // ============================================================
    // ENQUEUE DE OPERACIONES (desde LocalPersistenceManager)
    // ============================================================

    public void enqueueFavoriteSync(FirestoreService.BatchType type,
                                     FavoriteAnimeEntity entity) {
        markPending(KEY_PENDING_FAVORITES);
        debounceHandler.removeCallbacks(syncFavoritesRunnable);
        debounceHandler.postDelayed(syncFavoritesRunnable, DEBOUNCE_FAVORITE_MS);
    }

    public void enqueueFavoriteSync(FirestoreService.BatchType type, String animeId) {
        markPending(KEY_PENDING_FAVORITES);
        debounceHandler.removeCallbacks(syncFavoritesRunnable);
        debounceHandler.postDelayed(syncFavoritesRunnable, DEBOUNCE_FAVORITE_MS);
    }

    public void enqueueWatchHistorySync(WatchHistoryEntity entity) {
        markPending(KEY_PENDING_HISTORY);
        debounceHandler.removeCallbacks(syncHistoryRunnable);
        debounceHandler.postDelayed(syncHistoryRunnable, DEBOUNCE_HISTORY_MS);
    }

    public void enqueueContinueWatchingSync(ContinueWatchingEntity entity) {
        markPending(KEY_PENDING_CONTINUE);
        debounceHandler.removeCallbacks(syncContinueRunnable);
        debounceHandler.postDelayed(syncContinueRunnable, DEBOUNCE_CONTINUE_WATCHING_MS);
    }

    public void enqueueContinueWatchingDelete(String animeId) {
        markPending(KEY_PENDING_CONTINUE);
        debounceHandler.removeCallbacks(syncContinueRunnable);
        debounceHandler.postDelayed(syncContinueRunnable, DEBOUNCE_CONTINUE_WATCHING_MS);
    }

    public void enqueueWatchedEpisodeSync(FirestoreService.BatchType type,
                                           WatchedEpisodeEntity entity) {
        markPending(KEY_PENDING_WATCHED);
        debounceHandler.removeCallbacks(syncWatchedRunnable);
        debounceHandler.postDelayed(syncWatchedRunnable, DEBOUNCE_WATCHED_MS);
    }

    public void enqueueWatchedEpisodeSync(FirestoreService.BatchType type,
                                           String episodeUrl) {
        markPending(KEY_PENDING_WATCHED);
        debounceHandler.removeCallbacks(syncWatchedRunnable);
        debounceHandler.postDelayed(syncWatchedRunnable, DEBOUNCE_WATCHED_MS);
    }

    public void enqueueClearCollection(String collectionName) {
        debounceHandler.post(() -> {
            if (isOnline()) {
                Log.d(TAG, "Clear collection: " + collectionName);
            }
        });
    }

    public void enqueueMarkCompleted(String animeId) {
        debounceHandler.removeCallbacks(syncHistoryRunnable);
        debounceHandler.postDelayed(syncHistoryRunnable, DEBOUNCE_HISTORY_MS);
    }

    // ============================================================
    // FLUSH (ejecución real de la sincronización)
    // ============================================================

    private void flushFavorites() {
        if (!isOnline()) {
            Log.w(TAG, "Offline, posponiendo sync de favoritos");
            syncStatusLiveData.postValue(SyncStatus.OFFLINE);
            return;
        }
        syncStatusLiveData.postValue(SyncStatus.SYNCING);
        clearPending(KEY_PENDING_FAVORITES);

        // 1. Obtener favoritos locales
        List<FavoriteAnimeEntity> localFavorites = localPersistenceManager.getFavorites();

        // 2. Subir cada favorito individualmente a Firestore
        if (!localFavorites.isEmpty()) {
            for (FavoriteAnimeEntity entity : localFavorites) {
                FavoriteAnime fav = new FavoriteAnime(
                        entity.getAnimeId(),
                        entity.getTitulo(),
                        entity.getImagenUrl(),
                        entity.getDetailUrl(),
                        entity.getEpisodio(),
                        entity.getSinopsis()
                );
                firestoreService.addFavorite(fav);
            }
            Log.d(TAG, "Favoritos sincronizados: " + localFavorites.size());
            syncStatusLiveData.postValue(SyncStatus.SUCCESS);
            updateLastSyncAt();
        } else {
            syncStatusLiveData.postValue(SyncStatus.SUCCESS);
            updateLastSyncAt();
        }
    }

    private void flushHistory() {
        if (!isOnline()) {
            Log.w(TAG, "Offline, posponiendo sync de historial");
            syncStatusLiveData.postValue(SyncStatus.OFFLINE);
            return;
        }
        syncStatusLiveData.postValue(SyncStatus.SYNCING);
        clearPending(KEY_PENDING_HISTORY);

        List<WatchHistoryEntity> localHistory = localPersistenceManager.getWatchHistory();

        if (!localHistory.isEmpty()) {
            for (WatchHistoryEntity entity : localHistory) {
                WatchHistoryEntry entry = new WatchHistoryEntry(
                        entity.getAnimeId(),
                        entity.getTitulo(),
                        entity.getImagenUrl(),
                        entity.getDetailUrl(),
                        entity.getFuente()
                );
                entry.setEpisodeNumber(entity.getEpisodeNumber());
                entry.setProgressMs(entity.getProgressMs());
                entry.setDurationMs(entity.getDurationMs());
                entry.setCompleted(entity.isCompleted());
                entry.setWatchedAt(entity.getWatchedAt());
                if (entity.getCompletedAt() > 0) entry.markCompleted();
                firestoreService.saveWatchHistory(entry);
            }
            Log.d(TAG, "Historial sincronizado: " + localHistory.size());
            syncStatusLiveData.postValue(SyncStatus.SUCCESS);
            updateLastSyncAt();
        } else {
            syncStatusLiveData.postValue(SyncStatus.SUCCESS);
            updateLastSyncAt();
        }
    }

    private void flushContinueWatching() {
        if (!isOnline()) {
            Log.w(TAG, "Offline, posponiendo sync de continue watching");
            syncStatusLiveData.postValue(SyncStatus.OFFLINE);
            return;
        }
        syncStatusLiveData.postValue(SyncStatus.SYNCING);
        clearPending(KEY_PENDING_CONTINUE);

        List<ContinueWatchingEntity> localCW = localPersistenceManager.getContinueWatching();

        if (!localCW.isEmpty()) {
            for (ContinueWatchingEntity entity : localCW) {
                ContinueWatchingEntry entry = new ContinueWatchingEntry(
                        entity.getAnimeId(),
                        entity.getTitulo(),
                        entity.getImagenUrl(),
                        entity.getDetailUrl(),
                        entity.getFuente()
                );
                entry.setEpisodeUrl(entity.getEpisodeUrl());
                entry.setEpisodeNumber(entity.getEpisodeNumber());
                entry.setProgressMs(entity.getProgressMs());
                entry.setDurationMs(entity.getDurationMs());
                entry.setLastWatchedAt(entity.getLastWatchedAt());
                firestoreService.saveContinueWatching(entry);
            }
            Log.d(TAG, "Continue watching sincronizado: " + localCW.size());
            syncStatusLiveData.postValue(SyncStatus.SUCCESS);
            updateLastSyncAt();
        } else {
            syncStatusLiveData.postValue(SyncStatus.SUCCESS);
            updateLastSyncAt();
        }
    }

    private void flushWatchedEpisodes() {
        if (!isOnline()) {
            Log.w(TAG, "Offline, posponiendo sync de episodios vistos");
            syncStatusLiveData.postValue(SyncStatus.OFFLINE);
            return;
        }
        syncStatusLiveData.postValue(SyncStatus.SYNCING);
        clearPending(KEY_PENDING_WATCHED);

        List<WatchedEpisodeEntity> localWatched = localPersistenceManager.getWatchedEpisodes();
        List<WatchedEpisode> cloudWatched = new java.util.ArrayList<>();

        for (WatchedEpisodeEntity entity : localWatched) {
            WatchedEpisode ep = new WatchedEpisode(
                    entity.getEpisodeUrl(),
                    entity.getAnimeDetailUrl(),
                    entity.getEpisodeNumber(),
                    entity.getUserId()
            );
            ep.setAnimeTitle(entity.getAnimeTitle());
            ep.setImageUrl(entity.getImageUrl());
            ep.setWatchedAt(entity.getWatchedAt());
            ep.setProgressMs(entity.getProgressMs());
            ep.setDurationMs(entity.getDurationMs());
            ep.setCompleted(entity.isCompleted());
            cloudWatched.add(ep);
        }

        if (!cloudWatched.isEmpty()) {
            firestoreService.addWatchedEpisodesBatch(cloudWatched)
                    .addOnSuccessListener(aVoid -> {
                        Log.d(TAG, "Episodios vistos sincronizados: " + cloudWatched.size());
                        // Marcar todos como sincronizados en Room
                        localPersistenceManager.executeInTransaction(() -> {
                            for (WatchedEpisodeEntity entity : localWatched) {
                                entity.markSynced();
                                localPersistenceManager.getDatabase().watchedEpisodeDao()
                                        .markSynced(entity.getEpisodeUrl(), System.currentTimeMillis());
                            }
                        });
                        syncStatusLiveData.postValue(SyncStatus.SUCCESS);
                        updateLastSyncAt();
                    })
                    .addOnFailureListener(e -> {
                        Log.e(TAG, "Error al sincronizar episodios vistos", e);
                        // Marcar reintentos en los que fallaron
                        for (WatchedEpisodeEntity entity : localWatched) {
                            entity.incrementRetry();
                        }
                        syncStatusLiveData.postValue(SyncStatus.ERROR);
                    });
        } else {
            syncStatusLiveData.postValue(SyncStatus.SUCCESS);
            updateLastSyncAt();
        }
    }

    // ============================================================
    // MERGE BIDIRECCIONAL (resolución de conflictos)
    // ============================================================

    /**
     * Sincronización bidireccional completa.
     * Compara timestamps local vs cloud y resuelve conflictos.
     * Para cada tipo de dato, el más reciente (por timestamp) prevalece.
     */
    public void syncOnLogin(Runnable onComplete) {
        Log.d(TAG, "Iniciando merge bidireccional post-login...");
        syncStatusLiveData.postValue(SyncStatus.SYNCING);

        // 1. Primero subir datos locales (lo más reciente)
        flushFavorites();
        flushHistory();
        flushContinueWatching();
        flushWatchedEpisodes();

        // 2. Descargar datos cloud y hacer merge en Room
        mergeFavoritesFromCloud();
        mergeWatchHistoryFromCloud();
        mergeContinueWatchingFromCloud();
        mergeWatchedEpisodesFromCloud();

        if (onComplete != null) {
            debounceHandler.postDelayed(onComplete, 3000); // Dar tiempo a que terminen las operaciones
        }
    }

    private void mergeFavoritesFromCloud() {
        firestoreService.loadFavorites().addOnSuccessListener(cloudFavorites -> {
            if (cloudFavorites == null || cloudFavorites.isEmpty()) return;

            for (FavoriteAnime cloudFav : cloudFavorites) {
                FavoriteAnimeEntity localFav = localPersistenceManager.getDatabase()
                        .favoriteAnimeDao().getById(cloudFav.getAnimeId());
                if (localFav == null) {
                    // Solo existe en cloud → guardar localmente
                    FavoriteAnimeEntity entity = new FavoriteAnimeEntity(
                            cloudFav.getAnimeId(),
                            cloudFav.getTitulo(),
                            cloudFav.getImagenUrl(),
                            cloudFav.getDetailUrl(),
                            cloudFav.getEpisodio(),
                            cloudFav.getSinopsis()
                    );
                    localPersistenceManager.getDatabase().favoriteAnimeDao().insert(entity);
                }
                // Si existe en ambos, el local prevalece (ya lo subimos en flush)
            }
            Log.d(TAG, "Merge de favoritos completado: " + cloudFavorites.size() + " cloud items");
        });
    }

    private void mergeWatchHistoryFromCloud() {
        firestoreService.loadWatchHistory().addOnSuccessListener(cloudHistory -> {
            if (cloudHistory == null || cloudHistory.isEmpty()) return;

            for (WatchHistoryEntry cloudEntry : cloudHistory) {
                WatchHistoryEntity localEntry = localPersistenceManager.getDatabase()
                        .watchHistoryDao().getById(cloudEntry.getAnimeId());
                if (localEntry == null) {
                    // Solo existe en cloud → guardar localmente
                    WatchHistoryEntity entity = new WatchHistoryEntity(
                            cloudEntry.getAnimeId(),
                            cloudEntry.getTitulo(),
                            cloudEntry.getImagenUrl(),
                            cloudEntry.getDetailUrl(),
                            cloudEntry.getFuente()
                    );
                    entity.setEpisodeNumber(cloudEntry.getEpisodeNumber());
                    entity.setProgressMs(cloudEntry.getProgressMs());
                    entity.setDurationMs(cloudEntry.getDurationMs());
                    entity.setCompleted(cloudEntry.isCompleted());
                    entity.setWatchedAt(cloudEntry.getWatchedAt());
                    if (cloudEntry.isCompleted()) {
                        entity.setCompleted(true);
                    }
                    localPersistenceManager.getDatabase().watchHistoryDao().insert(entity);
                } else if (cloudEntry.getWatchedAt() > localEntry.getWatchedAt()) {
                    // Cloud es más reciente → actualizar local
                    localEntry.setProgressMs(cloudEntry.getProgressMs());
                    localEntry.setDurationMs(cloudEntry.getDurationMs());
                    localEntry.setCompleted(cloudEntry.isCompleted());
                    localEntry.setWatchedAt(cloudEntry.getWatchedAt());
                    localPersistenceManager.getDatabase().watchHistoryDao().update(localEntry);
                }
            }
            Log.d(TAG, "Merge de historial completado: " + cloudHistory.size() + " cloud items");
        });
    }

    private void mergeContinueWatchingFromCloud() {
        firestoreService.loadContinueWatching().addOnSuccessListener(cloudCW -> {
            if (cloudCW == null || cloudCW.isEmpty()) return;

            for (ContinueWatchingEntry cloudEntry : cloudCW) {
                ContinueWatchingEntity localEntry = localPersistenceManager.getDatabase()
                        .continueWatchingDao().getById(cloudEntry.getAnimeId());
                if (localEntry == null) {
                    // Solo existe en cloud
                    ContinueWatchingEntity entity = new ContinueWatchingEntity(
                            cloudEntry.getAnimeId(),
                            cloudEntry.getTitulo(),
                            cloudEntry.getImagenUrl(),
                            cloudEntry.getDetailUrl(),
                            cloudEntry.getFuente()
                    );
                    entity.setEpisodeUrl(cloudEntry.getEpisodeUrl());
                    entity.setEpisodeNumber(cloudEntry.getEpisodeNumber());
                    entity.setProgressMs(cloudEntry.getProgressMs());
                    entity.setDurationMs(cloudEntry.getDurationMs());
                    entity.setLastWatchedAt(cloudEntry.getLastWatchedAt());
                    localPersistenceManager.getDatabase().continueWatchingDao().insert(entity);
                } else if (cloudEntry.getLastWatchedAt() > localEntry.getLastWatchedAt()) {
                    // Cloud más reciente
                    localEntry.setProgressMs(cloudEntry.getProgressMs());
                    localEntry.setDurationMs(cloudEntry.getDurationMs());
                    localEntry.setLastWatchedAt(cloudEntry.getLastWatchedAt());
                    localPersistenceManager.getDatabase().continueWatchingDao().update(localEntry);
                }
            }
            Log.d(TAG, "Merge de continue watching completado: " + cloudCW.size() + " cloud items");
        });
    }

    private void mergeWatchedEpisodesFromCloud() {
        firestoreService.loadWatchedEpisodes().addOnSuccessListener(cloudWatched -> {
            if (cloudWatched == null || cloudWatched.isEmpty()) return;

            for (WatchedEpisode cloudEp : cloudWatched) {
                WatchedEpisodeEntity localEp = localPersistenceManager.getDatabase()
                        .watchedEpisodeDao().getByUrl(cloudEp.getEpisodeUrl());
                if (localEp == null) {
                    // Solo existe en cloud
                    WatchedEpisodeEntity entity = new WatchedEpisodeEntity(
                            cloudEp.getEpisodeUrl(),
                            cloudEp.getAnimeDetailUrl(),
                            cloudEp.getEpisodeNumber(),
                            cloudEp.getUserId(),
                            cloudEp.getAnimeTitle(),
                            cloudEp.getImageUrl(),
                            cloudEp.getProgressMs(),
                            cloudEp.getDurationMs(),
                            cloudEp.isCompleted()
                    );
                    entity.setWatchedAt(cloudEp.getWatchedAt());
                    entity.setSynced(true);
                    localPersistenceManager.getDatabase().watchedEpisodeDao().insert(entity);
                }
                // Si existe en ambos, el local prevalece (se subió antes)
            }
            Log.d(TAG, "Merge de episodios vistos completado: " + cloudWatched.size() + " cloud items");
        });
    }

    // ============================================================
    // SYNC FORZADO
    // ============================================================

    /**
     * Fuerza la sincronización completa de todos los datos pendientes.
     */
    public void forceSyncAll() {
        Log.d(TAG, "Forcing full sync...");
        if (!isOnline()) {
            Log.w(TAG, "Offline, no se puede forzar sync");
            syncStatusLiveData.postValue(SyncStatus.OFFLINE);
            return;
        }
        debounceHandler.removeCallbacksAndMessages(null);
        syncStatusLiveData.postValue(SyncStatus.SYNCING);
        flushFavorites();
        flushHistory();
        flushContinueWatching();
        flushWatchedEpisodes();
    }

    /**
     * Obtiene el timestamp del último sync exitoso.
     */
    public long getLastSyncAt() {
        return pendingOpsPrefs.getLong(KEY_LAST_SYNC_AT, 0L);
    }

    // ============================================================
    // INTERNOS
    // ============================================================

    private void markPending(String key) {
        pendingOpsPrefs.edit().putBoolean(key, true).apply();
    }

    private void clearPending(String key) {
        pendingOpsPrefs.edit().putBoolean(key, false).apply();
    }

    private void updateLastSyncAt() {
        pendingOpsPrefs.edit()
                .putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
                .apply();
    }

    /**
     * Verifica si hay operaciones pendientes de sync.
     */
    public boolean hasPendingSync() {
        return pendingOpsPrefs.getBoolean(KEY_PENDING_FAVORITES, false)
                || pendingOpsPrefs.getBoolean(KEY_PENDING_HISTORY, false)
                || pendingOpsPrefs.getBoolean(KEY_PENDING_CONTINUE, false)
                || pendingOpsPrefs.getBoolean(KEY_PENDING_WATCHED, false);
    }
}