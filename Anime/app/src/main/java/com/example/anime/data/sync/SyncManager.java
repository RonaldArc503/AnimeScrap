package com.example.anime.data.sync;

import android.content.Context;
import com.example.anime.auth.LocalAccountData;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.remote.FirestoreService;

import java.util.ArrayList;
import java.util.List;

public class SyncManager {

    private static final String TAG = "SyncManager";
    private static volatile SyncManager INSTANCE;

    private final Context context;
    private final SyncEngine syncEngine;
    private final LocalPersistenceManager localPersistenceManager;
    private final SyncMetricsLogger metricsLogger;

    private final MutableLiveData<SyncStatus> syncStatusLiveData = new MutableLiveData<>(SyncStatus.IDLE);

    private final java.util.List<Runnable> syncCompleteListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public enum SyncStatus {
        IDLE, SYNCING, SUCCESS, ERROR, OFFLINE
    }

    public void addSyncCompleteListener(Runnable listener) {
        if (listener != null) syncCompleteListeners.add(listener);
    }

    public void removeSyncCompleteListener(Runnable listener) {
        if (listener != null) syncCompleteListeners.remove(listener);
    }

    public void notifySyncComplete() {
        for (Runnable r : syncCompleteListeners) {
            try { r.run(); } catch (Exception ignored) {}
        }
    }

    private SyncManager(Context context) {
        this.context = context.getApplicationContext();
        this.syncEngine = SyncEngine.getInstance(context);
        this.localPersistenceManager = LocalPersistenceManager.getInstance(context);
        this.metricsLogger = new SyncMetricsLogger(context);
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

    public LiveData<SyncStatus> getSyncStatus() {
        return syncStatusLiveData;
    }

    public void enqueueFavoriteSync(FirestoreService.BatchType type, FavoriteAnimeEntity entity) {
        String action = type == FirestoreService.BatchType.DELETE
                ? SyncOperation.ACTION_DELETE : SyncOperation.ACTION_SET;
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_FAVORITE, action, entity.getAnimeId(), null, 0);
        syncEngine.enqueueOperation(op);
    }

    public void enqueueFavoriteSync(FirestoreService.BatchType type, String animeId) {
        String action = type == FirestoreService.BatchType.DELETE
                ? SyncOperation.ACTION_DELETE : SyncOperation.ACTION_SET;
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_FAVORITE, action, animeId, null, 0);
        syncEngine.enqueueOperation(op);
    }

    public void enqueueWatchHistorySync(WatchHistoryEntity entity) {
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET,
                entity.getAnimeId(), null, 0);
        syncEngine.enqueueOperation(op);
    }

    public void enqueueContinueWatchingSync(ContinueWatchingEntity entity) {
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_SET,
                entity.getAnimeId(), null, 0);
        syncEngine.enqueueOperation(op);
    }

    public void enqueueContinueWatchingDelete(String animeId) {
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_DELETE,
                animeId, null, 0);
        syncEngine.enqueueOperation(op);
    }

    public void enqueueWatchedEpisodeSync(FirestoreService.BatchType type, WatchedEpisodeEntity entity) {
        String action = type == FirestoreService.BatchType.DELETE
                ? SyncOperation.ACTION_DELETE : SyncOperation.ACTION_SET;
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_WATCHED, action, entity.getEpisodeUrl(), null, 0);
        syncEngine.enqueueOperation(op);
    }

    public void enqueueWatchedEpisodeSync(FirestoreService.BatchType type, String episodeUrl) {
        String action = type == FirestoreService.BatchType.DELETE
                ? SyncOperation.ACTION_DELETE : SyncOperation.ACTION_SET;
        SyncOperation op = new SyncOperation(
                SyncOperation.TYPE_WATCHED, action, episodeUrl, null, 0);
        syncEngine.enqueueOperation(op);
    }

    public void enqueueClearCollection(String collectionName) {
    }

    public void enqueueMarkCompleted(String animeId) {
    }

    public void syncOnLogin(Runnable onComplete) {
        long session = LocalAccountData.generation();
        syncStatusLiveData.postValue(SyncStatus.SYNCING);
        syncEngine.syncOnLogin(() -> {
            if (!LocalAccountData.isCurrent(session)
                    || LocalAccountData.currentUid() == null) {
                if (onComplete != null) onComplete.run();
                return;
            }
            syncStatusLiveData.postValue(SyncStatus.SUCCESS);
            // SyncEngine already projected the merged Room data. Repeat only if migration added data.
            if (SyncMigrationHelper.migrateIfNeeded(context)) {
                localPersistenceManager.refreshMemoryCacheSync();
                SyncPreferencesRestorer.restoreFromRoom(context, localPersistenceManager);
            }
            // Do not start a complete watched-episode/network scan while Home is rendering.
            // The tracker still runs from catalog refreshes and periodic work.
            notifySyncComplete();
            if (onComplete != null) {
                onComplete.run();
            }
        });
    }

    public void forceSyncAll() {
        syncEngine.forceSyncAll();
        com.example.anime.ContinueWatchingTracker.runTracking(context);
        notifySyncComplete();
    }

    public long getLastSyncAt() {
        return metricsLogger.getLastSyncAt();
    }

    public boolean hasPendingSync() {
        return syncEngine.getQueueSize() > 0;
    }
}
