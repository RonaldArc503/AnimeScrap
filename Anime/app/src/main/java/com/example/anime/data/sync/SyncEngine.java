package com.example.anime.data.sync;

import android.content.Context;
import android.util.Log;

import com.example.anime.WatchedManager;
import com.example.anime.data.local.AppDatabase;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.models.ContinueWatchingEntry;
import com.example.anime.data.models.FavoriteAnime;
import com.example.anime.data.models.UserProfile;
import com.example.anime.data.models.WatchedEpisode;
import com.example.anime.data.models.WatchHistoryEntry;
import com.example.anime.data.remote.FirestoreService;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

public class SyncEngine {

    private static final String TAG = "SyncEngine";
    private static final long TASK_TIMEOUT_SECONDS = 8L;
    private static volatile SyncEngine INSTANCE;

    private final Context context;
    private final FirestoreService firestoreService;
    private final SyncQueue syncQueue;
    private final AppDatabase appDatabase;
    private final NetworkObserver networkObserver;

    private final ExecutorService executor;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private boolean initialized = false;
    private com.google.firebase.firestore.ListenerRegistration cwRealtimeRegistration;

    private SyncEngine(Context context) {
        this.context = context.getApplicationContext();
        this.firestoreService = FirestoreService.getInstance();
        this.appDatabase = AppDatabase.getInstance(context);
        this.syncQueue = appDatabase.syncQueue();
        this.networkObserver = new NetworkObserver(context);
        this.executor = Executors.newFixedThreadPool(3);
    }

    public static SyncEngine getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (SyncEngine.class) {
                if (INSTANCE == null) {
                    INSTANCE = new SyncEngine(context);
                }
            }
        }
        return INSTANCE;
    }

    public void init() {
        if (initialized) return;
        initialized = true;
        networkObserver.init();
        networkObserver.setOnOnlineListener(this::processQueue);
        startRealtimeContinueWatchingListener();
        if (networkObserver.isConnected()) {
            processQueueDelayed();
        } else {
            Log.d(TAG, "init: offline, queue will be processed when connectivity is restored");
            scheduleInitialSyncWork();
        }
    }

    private void scheduleInitialSyncWork() {
        try {
            androidx.work.OneTimeWorkRequest syncRequest =
                    new androidx.work.OneTimeWorkRequest.Builder(SyncWorker.class)
                            .setInitialDelay(5, TimeUnit.SECONDS)
                            .addTag("initial_sync")
                            .build();
            androidx.work.WorkManager.getInstance(context).enqueue(syncRequest);
            Log.d(TAG, "Initial sync work scheduled (5s delay)");
        } catch (Exception e) {
            Log.w(TAG, "Failed to schedule initial sync work: " + e.getMessage());
        }
    }

    public interface OnSyncCompleteListener {
        void onSyncComplete();
    }
    private final List<OnSyncCompleteListener> syncCompleteListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public void addSyncCompleteListener(OnSyncCompleteListener listener) {
        if (listener != null && !syncCompleteListeners.contains(listener)) {
            syncCompleteListeners.add(listener);
        }
    }

    public void removeSyncCompleteListener(OnSyncCompleteListener listener) {
        if (listener != null) {
            syncCompleteListeners.remove(listener);
        }
    }

    private void notifySyncComplete() {
        for (OnSyncCompleteListener l : syncCompleteListeners) {
            try {
                l.onSyncComplete();
            } catch (Exception ignored) {}
        }
    }

    public void syncContinueWatchingFromCloud(Runnable onComplete) {
        if (!networkObserver.isConnected()) {
            if (onComplete != null) onComplete.run();
            return;
        }
        executor.execute(() -> {
            try {
                SyncRunStats stats = new SyncRunStats();
                downloadAndMergeContinueWatching(stats);
                downloadAndMergeWatchedEpisodes(stats);
                com.example.anime.data.local.LocalPersistenceManager.getInstance(context).refreshMemoryCacheSync();
                SyncPreferencesRestorer.restoreFromRoom(context,
                        com.example.anime.data.local.LocalPersistenceManager.getInstance(context));
                notifySyncComplete();
                Log.d(TAG, "syncContinueWatchingFromCloud completed: downloaded=" + stats.downloaded
                        + ", roomApplied=" + stats.roomApplied);
            } catch (Exception e) {
                Log.e(TAG, "Error in syncContinueWatchingFromCloud: " + e.getMessage());
            } finally {
                if (onComplete != null) {
                    onComplete.run();
                }
            }
        });
    }

    public void startRealtimeContinueWatchingListener() {
        if (cwRealtimeRegistration != null) return;
        try {
            cwRealtimeRegistration = firestoreService.listenToContinueWatching((snapshots, e) -> {
                if (e != null || snapshots == null || snapshots.isEmpty()) return;
                if (snapshots.getMetadata().hasPendingWrites()) return;
                executor.execute(() -> {
                    try {
                        SyncRunStats stats = new SyncRunStats();
                        downloadAndMergeContinueWatching(stats);
                        com.example.anime.data.local.LocalPersistenceManager.getInstance(context).refreshMemoryCacheSync();
                        SyncPreferencesRestorer.restoreFromRoom(context,
                                com.example.anime.data.local.LocalPersistenceManager.getInstance(context));
                        notifySyncComplete();
                        Log.d(TAG, "Realtime CW synced: downloaded=" + stats.downloaded
                                + ", applied=" + stats.roomApplied);
                    } catch (Exception ex) {
                        Log.w(TAG, "Realtime CW sync error: " + ex.getMessage());
                    }
                });
            });
            Log.d(TAG, "Realtime continue watching listener registered");
        } catch (Exception ex) {
            Log.w(TAG, "Failed to register realtime CW listener: " + ex.getMessage());
        }
    }

    public void stopRealtimeContinueWatchingListener() {
        if (cwRealtimeRegistration != null) {
            try {
                cwRealtimeRegistration.remove();
            } catch (Exception ignored) {}
            cwRealtimeRegistration = null;
        }
    }

    public void destroy() {
        stopRealtimeContinueWatchingListener();
        networkObserver.destroy();
        running.set(false);
    }

    public void enqueueOperation(SyncOperation operation) {
        if (operation == null || operation.getEntityId() == null || operation.getEntityId().trim().isEmpty()) {
            Log.w(TAG, "Ignoring sync operation without an entity id");
            return;
        }
        syncQueue.deleteByDataTypeAndEntity(operation.getDataType(), operation.getEntityId());
        syncQueue.enqueue(operation);
        if (networkObserver.isConnected()) {
            processQueueDelayed();
        }
    }

    public void enqueueOperations(List<SyncOperation> operations) {
        if (operations == null || operations.isEmpty()) return;
        int accepted = 0;
        for (SyncOperation operation : operations) {
            if (operation == null || operation.getEntityId() == null || operation.getEntityId().trim().isEmpty()) {
                continue;
            }
            syncQueue.deleteByDataTypeAndEntity(operation.getDataType(), operation.getEntityId());
            syncQueue.enqueue(operation);
            accepted++;
        }
        Log.d(TAG, "Enqueued " + accepted + " coalesced operations");
        if (networkObserver.isConnected()) {
            processQueueDelayed();
        }
    }

    public void processQueue() {
        if (!running.compareAndSet(false, true)) return;
        if (!networkObserver.isConnected()) {
            running.set(false);
            return;
        }

        executor.execute(() -> {
            long startedAt = System.currentTimeMillis();
            try {
                int processed = 0;
                int fatalErrors = 0;
                int discarded = 0;
                Map<String, Integer> processedByType = new HashMap<>();
                while (running.get() && networkObserver.isConnected() && fatalErrors < 5) {
                    List<SyncOperation> operations = syncQueue.getReady(System.currentTimeMillis());
                    if (operations.isEmpty()) break;
                    for (SyncOperation op : operations) {
                        if (!networkObserver.isConnected()) break;
                        boolean success = executeOperation(op);
                        if (success) {
                            syncQueue.dequeue(op);
                            processed++;
                            increment(processedByType, op.getDataType());
                        } else {
                            if (isFatalError(op.getLastError())) {
                                Log.e(TAG, "Fatal error, removing permanently: " + op.getId()
                                        + " error=" + op.getLastError());
                                syncQueue.dequeue(op);
                                fatalErrors++;
                                discarded++;
                            } else if (op.shouldRetry()) {
                                long nextRetry = op.computeNextRetry();
                                syncQueue.markFailed(op.getId(), op.getLastError(), nextRetry);
                            } else {
                                Log.w(TAG, "Operation exhausted retries, removing: " + op.getId());
                                syncQueue.dequeue(op);
                                discarded++;
                            }
                        }
                    }
                }
                if (processed > 0 || discarded > 0) {
                    Log.d(TAG, "Sync queue summary: uploaded=" + processed
                            + " byType=" + processedByType
                            + ", discarded=" + discarded
                            + ", remaining=" + syncQueue.count()
                            + ", durationMs=" + (System.currentTimeMillis() - startedAt));
                }
                if (fatalErrors >= 5) {
                    Log.e(TAG, "Too many fatal errors (" + fatalErrors + "), stopping queue processing");
                }
            } finally {
                running.set(false);
            }
        });
    }

    private void processQueueDelayed() {
        executor.execute(() -> {
            try { Thread.sleep(500); } catch (InterruptedException ignored) {}
            processQueue();
        });
    }

    private boolean executeOperation(SyncOperation op) {
        try {
            switch (op.getDataType()) {
                case SyncOperation.TYPE_FAVORITE:
                    return executeFavoriteOp(op);
                case SyncOperation.TYPE_HISTORY:
                    return executeHistoryOp(op);
                case SyncOperation.TYPE_WATCHED:
                    return executeWatchedOp(op);
                case SyncOperation.TYPE_CONTINUE:
                    return executeContinueOp(op);
                case SyncOperation.TYPE_PROFILE:
                    return executeProfileOp(op);
                default:
                    Log.w(TAG, "Unknown data type: " + op.getDataType());
                    return true;
            }
        } catch (Exception e) {
            Log.e(TAG, "Error executing operation", e);
            op.setLastError(e.getMessage());
            return false;
        }
    }

    private boolean executeFavoriteOp(SyncOperation op) {
        try {
            if (SyncOperation.ACTION_SET.equals(op.getAction())) {
                FavoriteAnimeEntity entity = appDatabase.favoriteAnimeDao().getById(op.getEntityId());
                if (entity == null) return true;
                FavoriteAnime fav = new FavoriteAnime(
                        entity.getAnimeId(), entity.getTitulo(), entity.getImagenUrl(),
                        entity.getDetailUrl(), entity.getEpisodio(), entity.getSinopsis());
                fav.setAddedAt(entity.getAddedAt());
                fav.setVersion(entity.getVersion());
                fav.setUpdatedAt(entity.getUpdatedAt());
                Tasks.await(firestoreService.addFavorite(fav), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                return true;
            } else if (SyncOperation.ACTION_DELETE.equals(op.getAction())) {
                Tasks.await(firestoreService.removeFavorite(op.getEntityId()), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                return true;
            }
        } catch (ExecutionException | InterruptedException | TimeoutException e) {
            op.setLastError(e.getMessage());
            return false;
        }
        return true;
    }

    private boolean executeHistoryOp(SyncOperation op) {
        try {
            if (SyncOperation.ACTION_SET.equals(op.getAction())) {
                WatchHistoryEntity entity = appDatabase.watchHistoryDao().getById(op.getEntityId());
                if (entity == null) return true;
                WatchHistoryEntry entry = new WatchHistoryEntry(
                        entity.getAnimeId(), entity.getTitulo(), entity.getImagenUrl(),
                        entity.getDetailUrl(), entity.getFuente());
                entry.setLastEpisodeUrl(entity.getLastEpisodeUrl());
                entry.setLastEpisodeNumber(entity.getLastEpisodeNumber());
                entry.setEpisodeNumber(entity.getEpisodeNumber());
                entry.setProgressMs(entity.getProgressMs());
                entry.setDurationMs(entity.getDurationMs());
                entry.setCompleted(entity.isCompleted());
                entry.setWatchedAt(entity.getWatchedAt());
                entry.setProgressPercent(entity.getProgressPercent());
                entry.setVersion(entity.getVersion());
                entry.setUpdatedAt(entity.getUpdatedAt());
                if (entity.getCompletedAt() > 0) entry.markCompleted();
                Tasks.await(firestoreService.saveWatchHistory(entry), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                return true;
            }
        } catch (ExecutionException | InterruptedException | TimeoutException e) {
            op.setLastError(e.getMessage());
            return false;
        }
        return true;
    }

    private boolean executeWatchedOp(SyncOperation op) {
        try {
            if (SyncOperation.ACTION_SET.equals(op.getAction())) {
                WatchedEpisodeEntity entity = appDatabase.watchedEpisodeDao().getByUrl(op.getEntityId());
                if (entity == null) return true;
                WatchedEpisode ep = new WatchedEpisode(
                        entity.getEpisodeUrl(), entity.getAnimeDetailUrl(),
                        entity.getEpisodeNumber(), entity.getUserId());
                ep.setAnimeTitle(entity.getAnimeTitle());
                ep.setImageUrl(entity.getImageUrl());
                ep.setWatchedAt(entity.getWatchedAt());
                ep.setProgressMs(entity.getProgressMs());
                ep.setDurationMs(entity.getDurationMs());
                ep.setCompleted(entity.isCompleted());
                ep.setVersion(entity.getVersion());
                ep.setUpdatedAt(entity.getUpdatedAt());
                Tasks.await(firestoreService.saveWatchedEpisode(ep), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                return true;
            } else if (SyncOperation.ACTION_DELETE.equals(op.getAction())) {
                Tasks.await(firestoreService.removeWatchedEpisode(op.getEntityId()), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                return true;
            }
        } catch (ExecutionException | InterruptedException | TimeoutException e) {
            op.setLastError(e.getMessage());
            return false;
        }
        return true;
    }

    private boolean executeContinueOp(SyncOperation op) {
        try {
            if (SyncOperation.ACTION_SET.equals(op.getAction())) {
                ContinueWatchingEntity entity = appDatabase.continueWatchingDao().getById(op.getEntityId());
                if (entity == null) {
                    Log.w(TAG, "executeContinueOp: entity not found for id=" + op.getEntityId());
                    return true;
                }
                ContinueWatchingEntry entry = new ContinueWatchingEntry(
                        entity.getAnimeId(), entity.getTitulo(), entity.getImagenUrl(),
                        entity.getDetailUrl(), entity.getFuente());
                entry.setEpisodeUrl(entity.getEpisodeUrl());
                entry.setEpisodeNumber(entity.getEpisodeNumber());
                entry.setProgressMs(entity.getProgressMs());
                entry.setDurationMs(entity.getDurationMs());
                entry.setLastWatchedAt(entity.getLastWatchedAt());
                entry.setHasNewEpisode(entity.isHasNewEpisode());
                entry.setVersion(entity.getVersion());
                entry.setUpdatedAt(entity.getUpdatedAt());
                entry.setProgressPercent(entity.getProgressPercent());
                Tasks.await(firestoreService.saveContinueWatching(entry), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                Log.d(TAG, "Continue watching synced to Firestore: " + op.getEntityId()
                        + " | titulo=" + entity.getTitulo()
                        + " | episodeUrl=" + entity.getEpisodeUrl()
                        + " | progressMs=" + entity.getProgressMs());
                return true;
            } else if (SyncOperation.ACTION_DELETE.equals(op.getAction())) {
                Tasks.await(firestoreService.removeContinueWatching(op.getEntityId()), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                Log.d(TAG, "Continue watching deleted from Firestore: " + op.getEntityId());
                return true;
            }
        } catch (ExecutionException | InterruptedException | TimeoutException e) {
            op.setLastError(e.getMessage());
            Log.e(TAG, "executeContinueOp failed for id=" + op.getEntityId() + ": " + e.getMessage());
            return false;
        }
        return true;
    }

    private boolean executeProfileOp(SyncOperation op) {
        return true;
    }

    public void syncOnLogin(Runnable onComplete) {
        Log.d(TAG, "Starting sync on login...");
        executor.execute(() -> {
            long startedAt = System.currentTimeMillis();
            SyncRunStats stats = new SyncRunStats();
            stats.pendingAtStart = queueSummary();
            try {
                downloadAndMergeAll(stats);
                stats.pendingAfterMerge = queueSummary();
                uploadLocalChanges();
                Log.d(TAG, "Login sync summary: pendingStart=" + stats.pendingAtStart
                        + ", downloaded=" + stats.downloaded
                        + ", roomApplied=" + stats.roomApplied
                        + ", queuedFromMerge=" + stats.queuedFromMerge
                        + ", pendingAfterMerge=" + stats.pendingAfterMerge
                        + ", durationMs=" + (System.currentTimeMillis() - startedAt));
            } catch (Exception e) {
                Log.e(TAG, "Error during login sync", e);
            } finally {
                // The Splash/Login flow must always be released. A transient sync
                // failure is recoverable (the queue will retry it) and must not
                // leave the user trapped after a cold restart.
                if (onComplete != null) {
                    onComplete.run();
                }
            }
        });
    }

    private void downloadAndMergeAll(SyncRunStats stats) {
        try {
            downloadAndMergeFavorites(stats);
            downloadAndMergeWatchHistory(stats);
            downloadAndMergeWatchedEpisodes(stats);
            downloadAndMergeContinueWatching(stats);
            com.example.anime.data.local.LocalPersistenceManager.getInstance(context).refreshMemoryCacheSync();
            SyncPreferencesRestorer.restoreFromRoom(context,
                    com.example.anime.data.local.LocalPersistenceManager.getInstance(context));
            notifySyncComplete();
            Log.d(TAG, "Download and merge completed");
        } catch (Exception e) {
            Log.e(TAG, "Error during download and merge", e);
        }
    }

    private void downloadAndMergeFavorites(SyncRunStats stats) {
        try {
            List<FavoriteAnime> cloudFavorites = Tasks.await(firestoreService.loadFavorites(), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (cloudFavorites == null || cloudFavorites.isEmpty()) return;

            appDatabase.runInTransaction(() -> {
                for (FavoriteAnime cloudFav : cloudFavorites) {
                    stats.downloaded++;
                    FavoriteAnimeEntity localFav = appDatabase.favoriteAnimeDao().getById(cloudFav.getAnimeId());
                    ConflictResolver.MergeResult<FavoriteAnimeEntity> result =
                            ConflictResolver.resolveFavorite(localFav, cloudFav.toEntity());
                    if (result.cloudWins) {
                        appDatabase.favoriteAnimeDao().insert(result.resolved);
                        stats.roomApplied++;
                    }
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Error merging favorites", e);
        }
    }

    private void downloadAndMergeWatchHistory(SyncRunStats stats) {
        try {
            List<WatchHistoryEntry> cloudHistory = Tasks.await(firestoreService.loadWatchHistory(), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (cloudHistory == null || cloudHistory.isEmpty()) return;

            appDatabase.runInTransaction(() -> {
                for (WatchHistoryEntry cloudEntry : cloudHistory) {
                    stats.downloaded++;
                    WatchHistoryEntity localEntry = appDatabase.watchHistoryDao().getById(cloudEntry.getAnimeId());
                    ConflictResolver.MergeResult<WatchHistoryEntity> result =
                            ConflictResolver.resolveWatchHistory(localEntry, cloudEntry.toEntity());
                    if (result.cloudWins) {
                        if (localEntry != null) {
                            appDatabase.watchHistoryDao().update(result.resolved);
                        } else {
                            appDatabase.watchHistoryDao().insert(result.resolved);
                        }
                        stats.roomApplied++;
                    } else if (result.localWins && !isSameHistoryState(localEntry, cloudEntry.toEntity())) {
                        if (enqueueIfNotExists(SyncOperation.TYPE_HISTORY,
                                SyncOperation.ACTION_SET,
                                result.resolved.getAnimeId())) stats.queuedFromMerge++;
                    }
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Error merging watch history", e);
        }
    }

    private void downloadAndMergeContinueWatching(SyncRunStats stats) {
        try {
            List<ContinueWatchingEntry> cloudCW = Tasks.await(firestoreService.loadContinueWatching(), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (cloudCW == null || cloudCW.isEmpty()) return;

            appDatabase.runInTransaction(() -> {
                for (ContinueWatchingEntry cloudEntry : cloudCW) {
                    stats.downloaded++;
                    ContinueWatchingEntity localEntry = appDatabase.continueWatchingDao().getById(cloudEntry.getAnimeId());
                    WatchHistoryEntity localHistory = appDatabase.watchHistoryDao().getById(cloudEntry.getAnimeId());
                    String cloudEpisodeUrl = WatchedManager.cleanUrl(cloudEntry.getEpisodeUrl());

                    if (!cloudEpisodeUrl.isEmpty() && appDatabase.watchedEpisodeDao().isWatched(cloudEpisodeUrl)) {
                        appDatabase.continueWatchingDao().deleteById(cloudEntry.getAnimeId());
                        if (enqueueIfNotExists(SyncOperation.TYPE_CONTINUE,
                                SyncOperation.ACTION_DELETE,
                                cloudEntry.getAnimeId())) stats.queuedFromMerge++;
                        continue;
                    }



                    if (localHistory != null && localHistory.isCompleted()) {
                        appDatabase.continueWatchingDao().deleteById(cloudEntry.getAnimeId());
                        if (enqueueIfNotExists(SyncOperation.TYPE_CONTINUE,
                                SyncOperation.ACTION_DELETE,
                                cloudEntry.getAnimeId())) stats.queuedFromMerge++;
                        continue;
                    }
                    ConflictResolver.MergeResult<ContinueWatchingEntity> result =
                            ConflictResolver.resolveContinueWatching(localEntry, cloudEntry.toEntity());
                    if (result.cloudWins) {
                        if (localEntry != null) {
                            appDatabase.continueWatchingDao().update(result.resolved);
                        } else {
                            appDatabase.continueWatchingDao().insert(result.resolved);
                        }
                        stats.roomApplied++;
                    } else if (result.localWins) {
                        if (enqueueIfNotExists(SyncOperation.TYPE_CONTINUE,
                                SyncOperation.ACTION_SET,
                                result.resolved.getAnimeId())) stats.queuedFromMerge++;
                    }
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Error merging continue watching", e);
        }
    }

    private void downloadAndMergeWatchedEpisodes(SyncRunStats stats) {
        try {
            List<WatchedEpisode> cloudWatched = Tasks.await(firestoreService.loadWatchedEpisodes(), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (cloudWatched == null || cloudWatched.isEmpty()) return;

            appDatabase.runInTransaction(() -> {
                for (WatchedEpisode cloudEp : cloudWatched) {
                    stats.downloaded++;
                    WatchedEpisodeEntity localEp = appDatabase.watchedEpisodeDao().getByUrl(cloudEp.getEpisodeUrl());
                    ConflictResolver.MergeResult<WatchedEpisodeEntity> result =
                            ConflictResolver.resolveWatchedEpisode(localEp, cloudEp.toEntity());
                    if (result.cloudWins) {
                        appDatabase.watchedEpisodeDao().insert(result.resolved);
                        stats.roomApplied++;
                    } else if (result.localWins && !isSameWatchedState(localEp, cloudEp.toEntity())) {
                        if (enqueueIfNotExists(SyncOperation.TYPE_WATCHED,
                                SyncOperation.ACTION_SET,
                                result.resolved.getEpisodeUrl())) stats.queuedFromMerge++;
                    }
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Error merging watched episodes", e);
        }
    }

    private void uploadLocalChanges() {
        List<SyncOperation> pendingOps = syncQueue.getAll();
        if (!pendingOps.isEmpty()) {
            processQueue();
        }
    }

    private boolean isFatalError(String errorMessage) {
        if (errorMessage == null) return false;
        String lower = errorMessage.toLowerCase();
        if (lower.contains("permission_denied") || lower.contains("permission denied")) return true;
        if (lower.contains("unauthenticated")) return true;
        if (lower.contains("auth/")) return true;
        return false;
    }

    private boolean enqueueIfNotExists(String dataType, String action, String entityId) {
        if (entityId == null || entityId.trim().isEmpty()) return false;
        if (syncQueue.countByEntity(dataType, action, entityId) == 0) {
            syncQueue.deleteByDataTypeAndEntity(dataType, entityId);
            syncQueue.enqueue(new SyncOperation(dataType, action, entityId, null, 0));
            return true;
        }
        return false;
    }

    private String queueSummary() {
        return "{favorite=" + syncQueue.countByType(SyncOperation.TYPE_FAVORITE)
                + ", history=" + syncQueue.countByType(SyncOperation.TYPE_HISTORY)
                + ", watched=" + syncQueue.countByType(SyncOperation.TYPE_WATCHED)
                + ", continue=" + syncQueue.countByType(SyncOperation.TYPE_CONTINUE)
                + ", total=" + syncQueue.count() + "}";
    }

    private static void increment(Map<String, Integer> counts, String type) {
        Integer value = counts.get(type);
        counts.put(type, value == null ? 1 : value + 1);
    }

    /** A conflict tie is not a local mutation and must not be uploaded again. */
    private static boolean isSameHistoryState(WatchHistoryEntity local, WatchHistoryEntity cloud) {
        return local != null && cloud != null
                && local.isCompleted() == cloud.isCompleted()
                && local.getEpisodeNumber() == cloud.getEpisodeNumber()
                && local.getProgressMs() == cloud.getProgressMs()
                && local.getProgressPercent() == cloud.getProgressPercent()
                && local.getWatchedAt() == cloud.getWatchedAt()
                && local.getVersion() == cloud.getVersion();
    }

    private static boolean isSameWatchedState(WatchedEpisodeEntity local, WatchedEpisodeEntity cloud) {
        return local != null && cloud != null
                && local.isCompleted() == cloud.isCompleted()
                && local.getProgressMs() == cloud.getProgressMs()
                && local.getProgressPercent() == cloud.getProgressPercent()
                && local.getWatchedAt() == cloud.getWatchedAt()
                && local.getVersion() == cloud.getVersion();
    }

    private static final class SyncRunStats {
        String pendingAtStart;
        String pendingAfterMerge;
        int downloaded;
        int roomApplied;
        int queuedFromMerge;
    }

    public void forceSyncAll() {
        if (!networkObserver.isConnected()) {
            Log.w(TAG, "Offline, cannot force sync");
            return;
        }
        List<FavoriteAnimeEntity> favorites = appDatabase.favoriteAnimeDao().getAll();
        for (FavoriteAnimeEntity f : favorites) {
            enqueueIfNotExists(SyncOperation.TYPE_FAVORITE, SyncOperation.ACTION_SET, f.getAnimeId());
        }
        List<WatchHistoryEntity> history = appDatabase.watchHistoryDao().getAll();
        for (WatchHistoryEntity h : history) {
            enqueueIfNotExists(SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET, h.getAnimeId());
        }
        List<ContinueWatchingEntity> cw = appDatabase.continueWatchingDao().getAll();
        for (ContinueWatchingEntity c : cw) {
            enqueueIfNotExists(SyncOperation.TYPE_CONTINUE, SyncOperation.ACTION_SET, c.getAnimeId());
        }
        List<WatchedEpisodeEntity> we = appDatabase.watchedEpisodeDao().getAll();
        for (WatchedEpisodeEntity w : we) {
            enqueueIfNotExists(SyncOperation.TYPE_WATCHED, SyncOperation.ACTION_SET, w.getEpisodeUrl());
        }
        processQueue();
    }

    /**
     * Fuerza el procesamiento de la cola de sync y espera hasta que se complete
     * o se alcance el timeout. Retorna true si la cola se vació completamente.
     */
    public boolean flushAndSync(long timeoutMs) {
        if (!networkObserver.isConnected()) {
            Log.w(TAG, "flushAndSync: offline, skipping");
            return false;
        }
        final CountDownLatch latch = new CountDownLatch(1);
        executor.execute(() -> {
            try {
                processQueue();
            } finally {
                latch.countDown();
            }
        });
        try {
            boolean completed = latch.await(timeoutMs, TimeUnit.MILLISECONDS);
            if (completed) {
                Log.d(TAG, "flushAndSync completed successfully");
            } else {
                Log.w(TAG, "flushAndSync timed out after " + timeoutMs + "ms");
            }
            return completed;
        } catch (InterruptedException e) {
            Log.w(TAG, "flushAndSync interrupted", e);
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public int getQueueSize() {
        return syncQueue.count();
    }

    public int getFailedCount() {
        return syncQueue.countFailed();
    }
}
