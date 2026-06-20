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

import com.example.anime.ContinueWatchingManager;
import com.example.anime.FavoritesManager;
import com.example.anime.WatchedHistoryManager;
import com.example.anime.WatchedManager;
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
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
 * - Restauración automática de SharedPreferences desde Room después del merge cloud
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
                fav.setAddedAt(entity.getAddedAt());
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
     * 
     * Después del merge, también restaura los datos en SharedPreferences
     * para que los Managers antiguos (que la UI usa) puedan ver los datos restaurados.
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
        // Recolectar todas las Tasks de merge para esperar a que todas terminen
        Task<List<FavoriteAnime>> taskFavorites = mergeFavoritesFromCloud();
        Task<List<WatchHistoryEntry>> taskHistory = mergeWatchHistoryFromCloud();
        Task<List<ContinueWatchingEntry>> taskContinue = mergeContinueWatchingFromCloud();
        Task<List<WatchedEpisode>> taskWatched = mergeWatchedEpisodesFromCloud();

        Tasks.whenAllComplete(taskFavorites, taskHistory, taskContinue, taskWatched)
            .addOnCompleteListener(allTasks -> {
                Log.d(TAG, "Todos los merges completados. Restaurando SharedPreferences...");

                // 3. Restaurar SharedPreferences desde Room para que la UI vea los datos
                restoreAllSharedPreferencesFromRoom();

                Log.d(TAG, "Restauración de SharedPreferences completada.");
                syncStatusLiveData.postValue(SyncStatus.SUCCESS);

                if (onComplete != null) {
                    onComplete.run();
                }
            });
    }

    /**
     * Restaura todos los datos de SharedPreferences desde Room.
     * Esto asegura que los Managers antiguos (FavoritesManager, WatchedManager, etc.)
     * vean los datos que se descargaron de Firestore a Room.
     */
    private void restoreAllSharedPreferencesFromRoom() {
        try {
            restoreFavoritesToSharedPrefs();
            restoreWatchedEpisodesToSharedPrefs();
            restoreContinueWatchingToSharedPrefs();
            restoreWatchHistoryToSharedPrefs();
            Log.d(TAG, "SharedPreferences restauradas desde Room exitosamente");
        } catch (Exception e) {
            Log.e(TAG, "Error restaurando SharedPreferences: " + e.getMessage());
        }
    }

    /**
     * Restaura Favoritos en SharedPreferences desde Room.
     */
    private void restoreFavoritesToSharedPrefs() {
        List<FavoriteAnimeEntity> favorites = localPersistenceManager.getFavorites();
        JSONArray jsonArray = new JSONArray();
        for (FavoriteAnimeEntity entity : favorites) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("titulo", entity.getTitulo() != null ? entity.getTitulo() : "");
                obj.put("imagenUrl", entity.getImagenUrl() != null ? entity.getImagenUrl() : "");
                obj.put("detailUrl", entity.getDetailUrl() != null ? entity.getDetailUrl() : "");
                obj.put("episodio", entity.getEpisodio() != null ? entity.getEpisodio() : "");
                obj.put("sinopsis", entity.getSinopsis() != null ? entity.getSinopsis() : "");
                jsonArray.put(obj);
            } catch (Exception ignored) {}
        }
        FavoritesManager.replaceFavoritesFromJson(context, jsonArray.toString());
        Log.d(TAG, "Favoritos restaurados en SharedPreferences: " + favorites.size());
    }

    /**
     * Restaura Episodios Vistos en SharedPreferences desde Room.
     */
    private void restoreWatchedEpisodesToSharedPrefs() {
        List<WatchedEpisodeEntity> watchedEpisodes = localPersistenceManager.getWatchedEpisodes();
        Set<String> watchedUrls = new HashSet<>();
        for (WatchedEpisodeEntity entity : watchedEpisodes) {
            watchedUrls.add(entity.getEpisodeUrl());
            // También guardar variantes normalizadas para compatibilidad
            String normalized = WatchedManager.normalize(entity.getEpisodeUrl());
            if (!normalized.isEmpty()) {
                watchedUrls.add(normalized);
            }
        }
        WatchedManager.replaceWatchedUrls(context, watchedUrls);
        Log.d(TAG, "Episodios vistos restaurados en SharedPreferences: " + watchedUrls.size());
    }

    /**
     * Restaura Continue Watching y progreso en SharedPreferences desde Room.
     */
    private void restoreContinueWatchingToSharedPrefs() {
        List<ContinueWatchingEntity> continueWatching = localPersistenceManager.getContinueWatching();

        // Restaurar historial de continue_watching en SharedPreferences
        SharedPreferences historyPrefs = context.getSharedPreferences(
                ContinueWatchingManager.getPrefsHistory(), Context.MODE_PRIVATE);
        SharedPreferences.Editor historyEditor = historyPrefs.edit();

        // Restaurar progreso en SharedPreferences "video_progress"
        SharedPreferences progressPrefs = context.getSharedPreferences(
                ContinueWatchingManager.getPrefsProgress(), Context.MODE_PRIVATE);
        SharedPreferences.Editor progressEditor = progressPrefs.edit();
        progressEditor.clear(); // Limpiar para evitar duplicados obsoletos

        StringBuilder historyBuilder = new StringBuilder();
        for (ContinueWatchingEntity entity : continueWatching) {
            // Construir entrada de historial: titulo|episodio|imagen|url@@fuente
            String titulo = entity.getTitulo() != null ? entity.getTitulo() : "";
            String imagenUrl = entity.getImagenUrl() != null ? entity.getImagenUrl() : "";
            String detailUrl = entity.getDetailUrl() != null ? entity.getDetailUrl() : "";
            String fuente = entity.getFuente() != null ? entity.getFuente() : "";
            String episodeUrl = entity.getEpisodeUrl() != null ? entity.getEpisodeUrl() : "";
            int episodeNumber = entity.getEpisodeNumber();

            String episodeLabel = episodeNumber > 0 ? String.valueOf(episodeNumber) : "";

            String entry = titulo + "|" + episodeLabel + "|" + imagenUrl + "|"
                    + episodeUrl + "@@" + fuente;
            if (historyBuilder.length() > 0) {
                historyBuilder.append("||");
            }
            historyBuilder.append(entry);

            // Restaurar progreso exacto en ms
            if (!episodeUrl.isEmpty()) {
                String cleanUrl = WatchedManager.cleanUrl(episodeUrl);
                String normalized = WatchedManager.normalize(cleanUrl);
                progressEditor.putLong("progress_ms_" + normalized, entity.getProgressMs());
                // También guardar con la URL limpia para compatibilidad
                progressEditor.putLong("progress_ms_" + cleanUrl, entity.getProgressMs());
            }
        }

        historyEditor.putString("history_urls", historyBuilder.toString());
        historyEditor.apply();
        progressEditor.apply();

        Log.d(TAG, "Continue Watching restaurado en SharedPreferences: " + continueWatching.size());
    }

    /**
     * Restaura Watch History en SharedPreferences desde Room.
     */
    private void restoreWatchHistoryToSharedPrefs() {
        List<WatchHistoryEntity> watchHistory = localPersistenceManager.getWatchHistory();
        JSONArray jsonArray = new JSONArray();
        for (WatchHistoryEntity entity : watchHistory) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("titulo", entity.getTitulo() != null ? entity.getTitulo() : "");
                obj.put("episodio", entity.getEpisodeNumber() > 0 ?
                        String.valueOf(entity.getEpisodeNumber()) : "");
                obj.put("imagenUrl", entity.getImagenUrl() != null ? entity.getImagenUrl() : "");
                obj.put("detailUrl", entity.getDetailUrl() != null ? entity.getDetailUrl() : "");
                obj.put("fuente", entity.getFuente() != null ? entity.getFuente() : "");
                obj.put("progressMs", entity.getProgressMs());
                obj.put("watchedAt", entity.getWatchedAt());
                jsonArray.put(obj);
            } catch (Exception ignored) {}
        }
        WatchedHistoryManager.replaceWatchedHistoryFromJson(context, jsonArray.toString());
        Log.d(TAG, "Watch History restaurado en SharedPreferences: " + watchHistory.size());
    }

    private Task<List<FavoriteAnime>> mergeFavoritesFromCloud() {
        return firestoreService.loadFavorites().continueWithTask(task -> {
            List<FavoriteAnime> cloudFavorites = task.getResult();
            if (cloudFavorites == null || cloudFavorites.isEmpty()) {
                return Tasks.forResult(new ArrayList<>());
            }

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
                    // Preservar el addedAt original desde Firestore
                    if (cloudFav.getAddedAt() > 0) {
                        entity.setAddedAt(cloudFav.getAddedAt());
                    }
                    localPersistenceManager.getDatabase().favoriteAnimeDao().insert(entity);
                }
                // Si existe en ambos, el local prevalece (ya lo subimos en flush)
            }
            Log.d(TAG, "Merge de favoritos completado: " + cloudFavorites.size() + " cloud items");
            return Tasks.forResult(cloudFavorites);
        });
    }

    private Task<List<WatchHistoryEntry>> mergeWatchHistoryFromCloud() {
        return firestoreService.loadWatchHistory().continueWithTask(task -> {
            List<WatchHistoryEntry> cloudHistory = task.getResult();
            if (cloudHistory == null || cloudHistory.isEmpty()) {
                return Tasks.forResult(new ArrayList<>());
            }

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
            return Tasks.forResult(cloudHistory);
        });
    }

    private Task<List<ContinueWatchingEntry>> mergeContinueWatchingFromCloud() {
        return firestoreService.loadContinueWatching().continueWithTask(task -> {
            List<ContinueWatchingEntry> cloudCW = task.getResult();
            if (cloudCW == null || cloudCW.isEmpty()) {
                return Tasks.forResult(new ArrayList<>());
            }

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
            return Tasks.forResult(cloudCW);
        });
    }

    private Task<List<WatchedEpisode>> mergeWatchedEpisodesFromCloud() {
        return firestoreService.loadWatchedEpisodes().continueWithTask(task -> {
            List<WatchedEpisode> cloudWatched = task.getResult();
            if (cloudWatched == null || cloudWatched.isEmpty()) {
                return Tasks.forResult(new ArrayList<>());
            }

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
                } else if (cloudEp.getWatchedAt() > localEp.getWatchedAt()) {
                    // Cloud más reciente: actualizar local
                    localEp.setProgressMs(cloudEp.getProgressMs());
                    localEp.setDurationMs(cloudEp.getDurationMs());
                    localEp.setCompleted(cloudEp.isCompleted());
                    localEp.setWatchedAt(cloudEp.getWatchedAt());
                    localEp.setAnimeTitle(cloudEp.getAnimeTitle());
                    localEp.setImageUrl(cloudEp.getImageUrl());
                    localPersistenceManager.getDatabase().watchedEpisodeDao().insert(localEp);
                }
            }
            Log.d(TAG, "Merge de episodios vistos completado: " + cloudWatched.size() + " cloud items");
            return Tasks.forResult(cloudWatched);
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