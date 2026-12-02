package com.example.anime.data.sync;

import android.content.Context;
import android.util.Log;

import com.example.anime.WatchedManager;
import com.example.anime.auth.LocalAccountData;
import com.example.anime.data.local.AppDatabase;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.EpisodeHistoryEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.models.ContinueWatchingEntry;
import com.example.anime.data.models.FavoriteAnime;
import com.example.anime.data.models.UserProfile;
import com.example.anime.data.models.WatchedEpisode;
import com.example.anime.data.models.WatchHistoryEntry;
import com.example.anime.data.remote.FirestoreService;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
    private static final long QUEUE_DEBOUNCE_MS = 2500L;
    private static final long LOGIN_SYNC_COOLDOWN_MS = 10 * 60 * 1000L; // 10 minutos entre cold starts
    private static final String PREFS_DELTA_SYNC = "sync_engine_delta_prefs";
    private static volatile SyncEngine INSTANCE;

    private final Context context;
    private final FirestoreService firestoreService;
    private final SyncQueue syncQueue;
    private final AppDatabase appDatabase;
    private final NetworkObserver networkObserver;

    private final ExecutorService executor;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean delayedQueueScheduled = new AtomicBoolean(false);
    private final AtomicBoolean playbackResetPreparing = new AtomicBoolean(false);
    private boolean initialized = false;
    private com.google.firebase.firestore.ListenerRegistration cwRealtimeRegistration;
    private com.google.firebase.firestore.ListenerRegistration playbackResetRegistration;
    private String cwListenerUid;
    private String playbackResetListenerUid;
    private final Object playbackRefreshLock = new Object();
    private final PlaybackRefreshGate playbackRefresh = new PlaybackRefreshGate(android.os.SystemClock::elapsedRealtime);

    private SyncEngine(Context context) {
        this.context = context.getApplicationContext();
        this.firestoreService = FirestoreService.getInstance();
        this.appDatabase = AppDatabase.getInstance(context);
        this.syncQueue = appDatabase.syncQueue();
        this.networkObserver = new NetworkObserver(context);
        this.executor = Executors.newSingleThreadExecutor();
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
        networkObserver.setOnOnlineListener(() -> {
            playbackRefresh.invalidate();
            processQueue();
        });
        startRealtimePlaybackResetListener();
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
        String key = playbackRefreshKey();
        if (!networkObserver.isConnected() || key == null) {
            playbackRefresh.invalidate();
            if (onComplete != null) onComplete.run();
            return;
        }
        if (!playbackRefresh.request(key, onComplete)) return;
        executor.execute(() -> {
            boolean success = false;
            try {
                if (!key.equals(playbackRefreshKey())) return;
                if (!reconcileCloudPlaybackGeneration()) return;
                SyncRunStats stats = new SyncRunStats();
                refreshPlayback(stats, key);
                projectPlaybackChanges(stats);
                success = !stats.failed && key.equals(playbackRefreshKey());
                Log.d(TAG, "syncContinueWatchingFromCloud completed: downloaded=" + stats.downloaded
                        + ", roomApplied=" + stats.roomApplied);
            } catch (Exception e) {
                Log.e(TAG, "Error in syncContinueWatchingFromCloud: " + e.getMessage());
            } finally {
                boolean invalidated = playbackRefresh.complete(key, success);
                if (invalidated || !Objects.equals(key, playbackRefreshKey())) syncContinueWatchingFromCloud(null);
            }
        });
    }

    private String playbackRefreshKey() {
        String uid = LocalAccountData.currentUid();
        return uid == null ? null : uid + ":" + PlaybackResetState.get(context, uid);
    }

    private void refreshPlayback(SyncRunStats stats, String key) {
        synchronized (playbackRefreshLock) {
            if (key == null || !key.equals(playbackRefreshKey())) { stats.failed = true; return; }
            playbackRefresh.select(key);
            if (playbackRefresh.isFresh(key)) return;
            long version = playbackRefresh.version();
            downloadAndMergeWatchedEpisodes(stats);
            if (!key.equals(playbackRefreshKey())) { stats.failed = true; return; }
            downloadAndMergeWatchHistory(stats);
            if (!key.equals(playbackRefreshKey())) { stats.failed = true; return; }
            downloadAndMergeContinueWatching(stats);
            if (!stats.failed && key.equals(playbackRefreshKey())) playbackRefresh.markSuccess(key, version);
        }
    }

    public synchronized void startRealtimeContinueWatchingListener() {
        long session = LocalAccountData.generation();
        String uid = LocalAccountData.currentUid();
        if (uid == null) return;
        if (cwRealtimeRegistration != null && uid.equals(cwListenerUid)) return;
        stopRealtimeContinueWatchingListener();
        try {
            cwRealtimeRegistration = firestoreService.listenToContinueWatching((snapshots, e) -> {
                if (!LocalAccountData.isCurrent(session)) return;
                if (e != null || snapshots == null) return;
                if (snapshots.getMetadata().hasPendingWrites()) return;
                executor.execute(() -> {
                    try {
                        if (!LocalAccountData.isCurrent(session)) return;
                        if (!reconcileCloudPlaybackGeneration()) return;
                        SyncRunStats stats = new SyncRunStats();
                        List<ContinueWatchingEntry> cloudCW = new ArrayList<>();
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            ContinueWatchingEntry entry = doc.toObject(ContinueWatchingEntry.class);
                            if (entry != null) {
                                cloudCW.add(entry);
                            }
                        }
                        mergeContinueWatchingEntries(cloudCW, stats);
                        if (!snapshots.getMetadata().isFromCache() && playbackSyncAllowed()) {
                            appDatabase.runInTransaction(() -> {
                                for (com.google.firebase.firestore.DocumentChange change : snapshots.getDocumentChanges()) {
                                    if (change.getType() != com.google.firebase.firestore.DocumentChange.Type.REMOVED) continue;
                                    ContinueWatchingEntry removed = change.getDocument().toObject(ContinueWatchingEntry.class);
                                    if (removed == null || removed.getReplayStartedAt() <= 0L
                                            || !matchesPlaybackGeneration(removed.getPlaybackGeneration())) continue;
                                    ContinueWatchingEntity local = appDatabase.continueWatchingDao().getById(removed.getAnimeId());
                                    if (local != null && local.getReplayStartedAt() == removed.getReplayStartedAt()) {
                                        appDatabase.continueWatchingDao().deleteById(removed.getAnimeId());
                                        stats.roomApplied++;
                                    }
                                }
                            });
                        }
                        projectPlaybackChanges(stats);
                        Log.d(TAG, "Realtime CW synced from snapshot: received=" + stats.downloaded
                                + ", applied=" + stats.roomApplied);
                    } catch (Exception ex) {
                        Log.w(TAG, "Realtime CW sync error: " + ex.getMessage());
                    }
                });
            });
            cwListenerUid = uid;
            Log.d(TAG, "Realtime continue watching listener registered");
        } catch (Exception ex) {
            Log.w(TAG, "Failed to register realtime CW listener: " + ex.getMessage());
        }
    }

    private void projectPlaybackChanges(SyncRunStats stats) {
        // Tracking changes can alter badges even when the local playback row wins.
        // Receiving the same documents again does not require rebuilding every projection.
        if (stats.roomApplied == 0 && !stats.trackingChanged) return;
        projectPlaybackChanges();
    }

    private void projectPlaybackChanges() {
        long session = LocalAccountData.generation();
        com.example.anime.data.local.LocalPersistenceManager persistence =
                com.example.anime.data.local.LocalPersistenceManager.getInstance(context);
        // The final playback snapshot must reach Room before rebuilding preferences from it.
        if (com.example.anime.ContinueWatchingTracker.deferDuringPlayback("sync.playback.projection",
                () -> persistence.executeAsync(() -> {
                    if (LocalAccountData.isCurrent(session)) projectPlaybackChanges();
                }))) return;
        android.os.Trace.beginSection("Episode.sync.projection");
        try {
            persistence.refreshMemoryCacheSync();
            SyncPreferencesRestorer.restoreFromRoom(context, persistence);
        } finally {
            android.os.Trace.endSection();
        }
        notifySyncComplete();
    }

    public synchronized void stopRealtimeContinueWatchingListener() {
        playbackRefresh.invalidate();
        if (cwRealtimeRegistration != null) {
            try {
                cwRealtimeRegistration.remove();
            } catch (Exception ignored) {}
            cwRealtimeRegistration = null;
        }
        cwListenerUid = null;
    }

    public void destroy() {
        clearSessionListeners();
        networkObserver.destroy();
        running.set(false);
    }

    private synchronized void startRealtimePlaybackResetListener() {
        long session = LocalAccountData.generation();
        String uid = LocalAccountData.currentUid();
        if (uid == null) return;
        if (playbackResetRegistration != null && uid.equals(playbackResetListenerUid)) return;
        if (playbackResetRegistration != null) playbackResetRegistration.remove();
        playbackResetRegistration = firestoreService.listenToPlaybackReset((snapshot, error) -> {
            if (!LocalAccountData.isCurrent(session)) return;
            if (error != null || snapshot == null || snapshot.getMetadata().hasPendingWrites()) return;
            executor.execute(() -> {
                if (!LocalAccountData.isCurrent(session)) return;
                if (reconcileCloudPlaybackGeneration()) {
                    notifySyncComplete();
                }
            });
        });
        playbackResetListenerUid = uid;
    }

    public void beginPlaybackReset() {
        playbackResetPreparing.set(true);
    }

    public void endPlaybackReset() {
        playbackResetPreparing.set(false);
        processQueue();
        processQueueDelayed();
    }

    private boolean hasPendingPlaybackReset() {
        String uid = LocalAccountData.currentUid();
        return uid != null && syncQueue.countByEntity(
                SyncOperation.TYPE_PLAYBACK_RESET, SyncOperation.ACTION_DELETE, uid) > 0;
    }

    private boolean playbackSyncAllowed() {
        return !playbackResetPreparing.get() && !hasPendingPlaybackReset();
    }

    private static String normalizedGeneration(String value) {
        return value == null ? "" : value;
    }

    private boolean matchesPlaybackGeneration(String value) {
        String uid = LocalAccountData.currentUid();
        return Objects.equals(normalizedGeneration(value), PlaybackResetState.get(context, uid));
    }

    private boolean reconcileCloudPlaybackGeneration() {
        if (!playbackSyncAllowed()) return false;
        String uid = LocalAccountData.currentUid();
        if (uid == null) return false;
        try {
            String cloud = firestoreService.loadPlaybackGenerationBlocking();
            if (!uid.equals(LocalAccountData.currentUid())) return false;
            String local = PlaybackResetState.get(context, uid);
            if (!Objects.equals(cloud, local)) {
                com.example.anime.data.local.LocalPersistenceManager.getInstance(context)
                        .clearPlaybackFromCloud();
                PlaybackResetState.set(context, uid, cloud);
                Log.i(TAG, "Applied playback reset from another device");
            }
            return playbackSyncAllowed();
        } catch (Exception e) {
            Log.w(TAG, "Cannot verify playback generation; postponing playback sync", e);
            return false;
        }
    }

    public void afterSessionSync(Runnable action) {
        executor.execute(action);
    }

    public synchronized void clearSessionListeners() {
        stopRealtimeContinueWatchingListener();
        if (playbackResetRegistration != null) playbackResetRegistration.remove();
        playbackResetRegistration = null;
        playbackResetListenerUid = null;
    }

    public void enqueueOperation(SyncOperation operation) {
        if (operation == null || operation.getEntityId() == null || operation.getEntityId().trim().isEmpty()) {
            Log.w(TAG, "Ignoring sync operation without an entity id");
            return;
        }
        long session = LocalAccountData.generation();
        if (LocalAccountData.currentUid() == null) return;
        executor.execute(() -> {
            if (!LocalAccountData.isCurrent(session)) return;
            try {
                syncQueue.deleteByDataTypeAndEntity(operation.getDataType(), operation.getEntityId());
                syncQueue.enqueue(operation);
                if (networkObserver.isConnected()) {
                    processQueueDelayed();
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to enqueue sync operation: " + e.getMessage());
            }
        });
    }

    public void enqueueOperations(List<SyncOperation> operations) {
        if (operations == null || operations.isEmpty() || LocalAccountData.currentUid() == null) return;
        long session = LocalAccountData.generation();
        executor.execute(() -> {
            if (!LocalAccountData.isCurrent(session)) return;
            try {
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
            } catch (Exception e) {
                Log.w(TAG, "Failed to enqueue sync operations: " + e.getMessage());
            }
        });
    }

    public void processQueue() {
        if (LocalAccountData.currentUid() == null) return;
        long session = LocalAccountData.generation();
        if (!running.compareAndSet(false, true)) return;
        if (!networkObserver.isConnected()) {
            running.set(false);
            return;
        }

        executor.execute(() -> {
            long startedAt = System.currentTimeMillis();
            try {
                if (!LocalAccountData.isCurrent(session)) return;
                boolean playbackReady = hasPendingPlaybackReset()
                        || reconcileCloudPlaybackGeneration();
                int processed = 0;
                int fatalErrors = 0;
                int discarded = 0;
                Map<String, Integer> processedByType = new HashMap<>();
                while (running.get() && LocalAccountData.isCurrent(session)
                        && networkObserver.isConnected() && fatalErrors < 5) {
                    List<SyncOperation> operations = syncQueue.getReady(System.currentTimeMillis());
                    if (operations.isEmpty()) break;
                    int attempted = 0;
                    for (SyncOperation op : operations) {
                        if (!networkObserver.isConnected() || !LocalAccountData.isCurrent(session)) break;
                        if (syncQueue.countById(op.getId()) == 0) continue;
                        if (SyncOperation.TYPE_PLAYBACK_RESET.equals(op.getDataType())) {
                            if (playbackResetPreparing.get()
                                    || !op.getEntityId().equals(LocalAccountData.currentUid())) continue;
                        } else if (!SyncOperation.TYPE_FAVORITE.equals(op.getDataType())
                                && !SyncOperation.TYPE_PROFILE.equals(op.getDataType())
                                && (!playbackReady || !playbackSyncAllowed())) {
                            continue;
                        }
                        attempted++;
                        boolean success = executeOperation(op);
                        if (success) {
                            syncQueue.dequeue(op);
                            if (SyncOperation.TYPE_PLAYBACK_RESET.equals(op.getDataType())) {
                                playbackReady = reconcileCloudPlaybackGeneration();
                            }
                            processed++;
                            increment(processedByType, op.getDataType());
                        } else {
                            if (SyncOperation.TYPE_PLAYBACK_RESET.equals(op.getDataType())) {
                                long retryAt = System.currentTimeMillis() + 60_000L;
                                syncQueue.markPlaybackResetRetry(op.getId(), op.getLastError(), retryAt);
                                schedulePlaybackResetRetry();
                            } else if (isFatalError(op.getLastError())) {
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
                    if (attempted == 0) break;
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

    private void schedulePlaybackResetRetry() {
        androidx.work.Constraints constraints = new androidx.work.Constraints.Builder()
                .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                .build();
        androidx.work.OneTimeWorkRequest work = new androidx.work.OneTimeWorkRequest.Builder(SyncWorker.class)
                .setConstraints(constraints)
                .setInitialDelay(60, TimeUnit.SECONDS)
                .addTag("playback_reset_retry")
                .build();
        androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
                "playback_reset_retry", androidx.work.ExistingWorkPolicy.REPLACE, work);
    }

    private void processQueueDelayed() {
        if (!delayedQueueScheduled.compareAndSet(false, true)) {
            return;
        }
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            delayedQueueScheduled.set(false);
            processQueue();
        }, QUEUE_DEBOUNCE_MS);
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
                case SyncOperation.TYPE_PLAYBACK_RESET:
                    return executePlaybackResetOp(op);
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
                entry.setCompletionUpdatedAt(entity.getCompletionUpdatedAt());
                entry.setCompletionEvidenceJson(entity.getCompletionEvidenceJson());
                entry.setCompletedAt(entity.getCompletedAt());
                entry.setWatchedAt(entity.getWatchedAt());
                entry.setProgressPercent(entity.getProgressPercent());
                entry.setTrackingStateJson(com.example.anime.tracking.WatchTrackingRepository.get(context).json(entity.getAnimeId()));
                entry.setEpisodeHistoryJson(EpisodeHistoryMerge.encode(
                        appDatabase.episodeHistoryDao().getByAnime(entity.getAnimeId())));
                entry.setPlaybackGeneration(PlaybackResetState.get(context, LocalAccountData.currentUid()));
                entry.setVersion(entity.getVersion());
                entry.setUpdatedAt(Math.max(entity.getUpdatedAt(), System.currentTimeMillis()));
                Tasks.await(firestoreService.saveWatchHistory(entry), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                return true;
            }
        } catch (ExecutionException | InterruptedException | TimeoutException e) {
            op.setLastError(e.getMessage());
            return false;
        }
        return true;
    }

    private boolean executePlaybackResetOp(SyncOperation op) {
        try {
            if (!op.getEntityId().equals(LocalAccountData.currentUid())) {
                op.setLastError("Playback reset belongs to another account");
                return false;
            }
            String generation = op.getJsonPayload();
            firestoreService.resetPlaybackCloudBlocking(generation);
            PlaybackResetState.set(context, LocalAccountData.currentUid(), generation);
            return true;
        } catch (Exception e) {
            op.setLastError(e.getMessage());
            Log.w(TAG, "Playback reset will retry", e);
            return false;
        }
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
                ep.setPlaybackGeneration(PlaybackResetState.get(context, LocalAccountData.currentUid()));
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
                entry.setReplayStartedAt(entity.getReplayStartedAt());
                entry.setHasNewEpisode(entity.isHasNewEpisode());
                entry.setTrackingStateJson(com.example.anime.tracking.WatchTrackingRepository.get(context).json(entity.getAnimeId()));
                entry.setPlaybackGeneration(PlaybackResetState.get(context, LocalAccountData.currentUid()));
                entry.setVersion(entity.getVersion());
                entry.setUpdatedAt(Math.max(entity.getUpdatedAt(), System.currentTimeMillis()));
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
        long session = LocalAccountData.generation();
        startRealtimePlaybackResetListener();
        startRealtimeContinueWatchingListener();
        Log.d(TAG, "Starting sync on login...");
        executor.execute(() -> {
            long startedAt = System.currentTimeMillis();
            SyncRunStats stats = new SyncRunStats();
            stats.pendingAtStart = queueSummary();
            try {
                if (!LocalAccountData.isCurrent(session) || LocalAccountData.currentUid() == null) return;
                downloadAndMergeAll(stats);
                if (!LocalAccountData.isCurrent(session)) return;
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

    private android.content.SharedPreferences getDeltaPrefs() {
        return context.getSharedPreferences(PREFS_DELTA_SYNC, Context.MODE_PRIVATE);
    }

    private void downloadAndMergeAll(SyncRunStats stats) {
        try {
            boolean playbackReady = reconcileCloudPlaybackGeneration();
            String uid = LocalAccountData.currentUid();
            if (uid != null && !uid.isEmpty()) {
                android.content.SharedPreferences prefs = getDeltaPrefs();
                long lastLoginSyncAt = prefs.getLong("last_login_sync_at_" + uid, 0L);
                long now = System.currentTimeMillis();
                boolean hasLocalData = !appDatabase.watchHistoryDao().getAll().isEmpty()
                        || !appDatabase.favoriteAnimeDao().getAll().isEmpty()
                        || !appDatabase.continueWatchingDao().getAll().isEmpty();
                if (hasLocalData && (now - lastLoginSyncAt) < LOGIN_SYNC_COOLDOWN_MS) {
                    com.example.anime.data.local.LocalPersistenceManager.getInstance(context).refreshMemoryCacheSync();
                    SyncPreferencesRestorer.restoreFromRoom(context,
                            com.example.anime.data.local.LocalPersistenceManager.getInstance(context));
                    notifySyncComplete();
                    Log.d(TAG, "Download and merge skipped (within 10m cooldown for uid=" + uid + ")");
                    return;
                }
                prefs.edit().putLong("last_login_sync_at_" + uid, now).apply();
            }

            if (uid == null || !uid.equals(LocalAccountData.currentUid())) return;
            downloadAndMergeFavorites(stats);
            if (!uid.equals(LocalAccountData.currentUid())) return;
            if (playbackReady && playbackSyncAllowed()) {
                refreshPlayback(stats, playbackRefreshKey());
            }
            if (!uid.equals(LocalAccountData.currentUid())) return;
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
            String uid = LocalAccountData.currentUid();
            android.content.SharedPreferences prefs = getDeltaPrefs();
            String syncKey = "last_fav_sync_" + (uid != null ? uid : "");
            List<FavoriteAnimeEntity> localFavorites = appDatabase.favoriteAnimeDao().getAll();
            boolean hasLocalFavs = localFavorites != null && !localFavorites.isEmpty();
            long lastSync = (uid != null && hasLocalFavs) ? prefs.getLong(syncKey, 0L) : 0L;

            List<FavoriteAnime> cloudFavorites = Tasks.await(
                    firestoreService.loadFavoritesSince(lastSync), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (uid == null || !uid.equals(LocalAccountData.currentUid())) return;
            long maxAddedAt = lastSync;
            if (cloudFavorites != null && !cloudFavorites.isEmpty()) {
                for (FavoriteAnime cf : cloudFavorites) {
                    if (cf != null && cf.getAddedAt() > maxAddedAt) {
                        maxAddedAt = cf.getAddedAt();
                    }
                }
                appDatabase.runInTransaction(() -> {
                    for (FavoriteAnime cloudFav : cloudFavorites) {
                        stats.downloaded++;
                        FavoriteAnimeEntity localFav = appDatabase.favoriteAnimeDao().getById(cloudFav.getAnimeId());
                        ConflictResolver.MergeResult<FavoriteAnimeEntity> result =
                                ConflictResolver.resolveFavorite(localFav, cloudFav.toEntity());
                        if (result.cloudWins) {
                            appDatabase.favoriteAnimeDao().insert(result.resolved);
                            stats.roomApplied++;
                        } else if (result.localWins && !isSameFavoriteState(localFav, cloudFav.toEntity())) {
                            if (enqueueIfNotExists(SyncOperation.TYPE_FAVORITE,
                                    SyncOperation.ACTION_SET,
                                    result.resolved.getAnimeId())) {
                                stats.queuedFromMerge++;
                            }
                        }
                    }
                });
            }

            // Solo subir favoritos locales faltantes en la primera sincronizaciÃƒÂ³n completa (lastSync == 0L)
            if (lastSync == 0L && localFavorites != null) {
                for (FavoriteAnimeEntity localFav : localFavorites) {
                    if (localFav == null || localFav.getAnimeId() == null) continue;
                    boolean foundInCloud = false;
                    if (cloudFavorites != null) {
                        for (FavoriteAnime cloudFav : cloudFavorites) {
                            if (localFav.getAnimeId().equals(cloudFav.getAnimeId())
                                    || CanonicalAnimeUtil.isSameAnime(localFav.getTitulo(), localFav.getDetailUrl(),
                                            cloudFav.getTitulo(), cloudFav.getDetailUrl())) {
                                foundInCloud = true;
                                break;
                            }
                        }
                    }
                    if (!foundInCloud) {
                        if (enqueueIfNotExists(SyncOperation.TYPE_FAVORITE,
                                SyncOperation.ACTION_SET,
                                localFav.getAnimeId())) {
                            stats.queuedFromMerge++;
                        }
                    }
                }
            }

            if (uid != null) {
                prefs.edit().putLong(syncKey, Math.max(maxAddedAt, System.currentTimeMillis() - 5000L)).apply();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error merging favorites", e);
        }
    }

    private void downloadAndMergeWatchHistory(SyncRunStats stats) {
        if (!playbackSyncAllowed()) return;
        try {
            String uid = LocalAccountData.currentUid();
            android.content.SharedPreferences prefs = getDeltaPrefs();
            String syncKey = "last_history_images_v3_" + (uid != null ? uid : "");
            boolean hasLocalHistory = !appDatabase.watchHistoryDao().getAll().isEmpty();
            long lastSync = (uid != null && hasLocalHistory) ? prefs.getLong(syncKey, 0L) : 0L;

            List<WatchHistoryEntry> cloudHistory = Tasks.await(
                    firestoreService.loadWatchHistorySince(lastSync), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (uid == null || !uid.equals(LocalAccountData.currentUid())) return;
            long maxUpdatedAt = lastSync;
            if (cloudHistory != null && !cloudHistory.isEmpty()) {
                for (WatchHistoryEntry ch : cloudHistory) {
                    if (ch != null && ch.getUpdatedAt() > maxUpdatedAt) {
                        maxUpdatedAt = ch.getUpdatedAt();
                    }
                }
                appDatabase.runInTransaction(() -> {
                    for (WatchHistoryEntry cloudEntry : cloudHistory) {
                        if (!playbackSyncAllowed()) break;
                        if (cloudEntry == null || cloudEntry.getAnimeId() == null
                                || cloudEntry.getAnimeId().isEmpty()
                                || !matchesPlaybackGeneration(cloudEntry.getPlaybackGeneration())) continue;
                        stats.downloaded++;
                        String localEpisodes = EpisodeHistoryMerge.encode(
                                appDatabase.episodeHistoryDao().getByAnime(cloudEntry.getAnimeId()));
                        String mergedEpisodes = EpisodeHistoryMerge.mergeJson(
                                localEpisodes, cloudEntry.getEpisodeHistoryJson());
                        for (EpisodeHistoryEntity mergedEpisode : EpisodeHistoryMerge.decode(mergedEpisodes)) {
                            if (!cloudEntry.getAnimeId().equals(mergedEpisode.animeId)) continue;
                            EpisodeHistoryEntity localEpisode = appDatabase.episodeHistoryDao().getByUrl(mergedEpisode.episodeUrl);
                            if (localEpisode == null || !EpisodeHistoryMerge.encode(java.util.Collections.singletonList(localEpisode))
                                    .equals(EpisodeHistoryMerge.encode(java.util.Collections.singletonList(mergedEpisode)))) {
                                appDatabase.episodeHistoryDao().insert(mergedEpisode);
                                stats.roomApplied++;
                            }
                        }
                        if (!mergedEpisodes.equals(EpisodeHistoryMerge.mergeJson(
                                "[]", cloudEntry.getEpisodeHistoryJson()))) {
                            enqueueIfNotExists(SyncOperation.TYPE_HISTORY, SyncOperation.ACTION_SET,
                                    cloudEntry.getAnimeId());
                        }
                        stats.trackingChanged |= com.example.anime.tracking.WatchTrackingRepository.get(context).mergeCloud(cloudEntry.getAnimeId(), cloudEntry.getTitulo(), cloudEntry.getImagenUrl(), cloudEntry.getDetailUrl(), cloudEntry.getFuente(), cloudEntry.getTrackingStateJson());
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
                        }
                        if (result.localWins && !isSameHistoryState(result.resolved, cloudEntry.toEntity())) {
                            if (enqueueIfNotExists(SyncOperation.TYPE_HISTORY,
                                    SyncOperation.ACTION_SET,
                                    result.resolved.getAnimeId())) stats.queuedFromMerge++;
                        }
                    }
                });
            }
            if (uid != null) {
                prefs.edit().putLong(syncKey, maxUpdatedAt).apply();
            }
        } catch (Exception e) {
            stats.failed = true;
            Log.e(TAG, "Error merging watch history", e);
        }
    }

    private void downloadAndMergeContinueWatching(SyncRunStats stats) {
        if (!playbackSyncAllowed()) return;
        try {
            String uid = LocalAccountData.currentUid();
            android.content.SharedPreferences prefs = getDeltaPrefs();
            String syncKey = "last_cw_tracking_v2_" + (uid != null ? uid : "");
            boolean hasLocalCW = !appDatabase.continueWatchingDao().getAll().isEmpty();
            long lastSync = (uid != null && hasLocalCW) ? prefs.getLong(syncKey, 0L) : 0L;

            List<ContinueWatchingEntry> cloudCW = Tasks.await(
                    firestoreService.loadContinueWatchingSince(lastSync), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (uid == null || !uid.equals(LocalAccountData.currentUid())) return;
            long maxWatchedAt = lastSync;
            if (cloudCW != null && !cloudCW.isEmpty()) {
                for (ContinueWatchingEntry cw : cloudCW) {
                    if (cw != null && cw.getLastWatchedAt() > maxWatchedAt) {
                        maxWatchedAt = cw.getLastWatchedAt();
                    }
                }
                mergeContinueWatchingEntries(cloudCW, stats);
            }
            if (uid != null) {
                prefs.edit().putLong(syncKey, Math.max(maxWatchedAt, System.currentTimeMillis() - 5000L)).apply();
            }
        } catch (Exception e) {
            stats.failed = true;
            Log.e(TAG, "Error merging continue watching", e);
        }
    }

    private void mergeContinueWatchingEntries(List<ContinueWatchingEntry> cloudCW, SyncRunStats stats) {
        if (!playbackSyncAllowed() || cloudCW == null || cloudCW.isEmpty()) return;
        appDatabase.runInTransaction(() -> {
            for (ContinueWatchingEntry cloudEntry : cloudCW) {
                if (!playbackSyncAllowed()) break;
                if (cloudEntry == null || cloudEntry.getAnimeId() == null) continue;
                if (!matchesPlaybackGeneration(cloudEntry.getPlaybackGeneration())) continue;
                stats.downloaded++;
                stats.trackingChanged |= com.example.anime.tracking.WatchTrackingRepository.get(context).mergeCloud(cloudEntry.getAnimeId(), cloudEntry.getTitulo(), cloudEntry.getImagenUrl(), cloudEntry.getDetailUrl(), cloudEntry.getFuente(), cloudEntry.getTrackingStateJson());
                ContinueWatchingEntity localEntry = appDatabase.continueWatchingDao().getById(cloudEntry.getAnimeId());
                WatchHistoryEntity localHistory = appDatabase.watchHistoryDao().getById(cloudEntry.getAnimeId());
                String cloudEpisodeUrl = WatchedManager.cleanUrl(cloudEntry.getEpisodeUrl());

                if (cloudEntry.getReplayStartedAt() <= 0L
                        && ((!cloudEpisodeUrl.isEmpty() && appDatabase.watchedEpisodeDao().isWatched(cloudEpisodeUrl))
                            || com.example.anime.CompletedManager.hasValidatedCompletion(context, localHistory))) {
                    boolean keepReplay = localEntry != null && localEntry.getReplayStartedAt() > 0L;
                    if (!keepReplay) {
                        appDatabase.continueWatchingDao().deleteById(cloudEntry.getAnimeId());
                        if (localEntry != null) stats.roomApplied++;
                    }
                    if (enqueueIfNotExists(SyncOperation.TYPE_CONTINUE,
                            keepReplay ? SyncOperation.ACTION_SET : SyncOperation.ACTION_DELETE,
                            cloudEntry.getAnimeId())) stats.queuedFromMerge++;
                    continue;
                }
                ConflictResolver.MergeResult<ContinueWatchingEntity> result =
                        ConflictResolver.resolveContinueWatching(localEntry, cloudEntry.toEntity());
                result.resolved.setHasNewEpisode(result.resolved.getReplayStartedAt() <= 0L
                        && com.example.anime.tracking.WatchTrackingRepository.get(context).isNew(
                                result.resolved.getTitulo(), result.resolved.getEpisodeUrl(), result.resolved.getProgressMs()));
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
    }

    private void downloadAndMergeWatchedEpisodes(SyncRunStats stats) {
        if (!playbackSyncAllowed()) return;
        try {
            String uid = LocalAccountData.currentUid();
            android.content.SharedPreferences prefs = getDeltaPrefs();
            String syncKey = "last_watched_sync_" + (uid != null ? uid : "");
            boolean hasLocalWatched = !appDatabase.watchedEpisodeDao().getAll().isEmpty();
            long lastSync = (uid != null && hasLocalWatched) ? prefs.getLong(syncKey, 0L) : 0L;

            List<WatchedEpisode> cloudWatched = Tasks.await(
                    firestoreService.loadWatchedEpisodesSince(lastSync), TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (uid == null || !uid.equals(LocalAccountData.currentUid())) return;
            long maxWatchedAt = lastSync;
            if (cloudWatched != null && !cloudWatched.isEmpty()) {
                for (WatchedEpisode we : cloudWatched) {
                    if (we != null && we.getWatchedAt() > maxWatchedAt) {
                        maxWatchedAt = we.getWatchedAt();
                    }
                }
                appDatabase.runInTransaction(() -> {
                    for (WatchedEpisode cloudEp : cloudWatched) {
                        if (!playbackSyncAllowed()) break;
                        if (cloudEp == null || !matchesPlaybackGeneration(cloudEp.getPlaybackGeneration())) continue;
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
            }
            if (uid != null) {
                prefs.edit().putLong(syncKey, Math.max(maxWatchedAt, System.currentTimeMillis() - 5000L)).apply();
            }
        } catch (Exception e) {
            stats.failed = true;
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
                && local.getCompletionUpdatedAt() == cloud.getCompletionUpdatedAt()
                && java.util.Objects.equals(local.getCompletionEvidenceJson(), cloud.getCompletionEvidenceJson())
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

    private static boolean isSameFavoriteState(FavoriteAnimeEntity local, FavoriteAnimeEntity cloud) {
        return local != null && cloud != null
                && Objects.equals(local.getAnimeId(), cloud.getAnimeId())
                && Objects.equals(local.getTitulo(), cloud.getTitulo())
                && Objects.equals(local.getDetailUrl(), cloud.getDetailUrl())
                && local.getVersion() == cloud.getVersion()
                && local.getAddedAt() == cloud.getAddedAt();
    }

    private static final class SyncRunStats {
        String pendingAtStart;
        String pendingAfterMerge;
        int downloaded;
        int roomApplied;
        boolean trackingChanged;
        boolean failed;
        int queuedFromMerge;
    }

    public void forceSyncAll() {
        long session = LocalAccountData.generation();
        if (LocalAccountData.currentUid() == null) return;
        executor.execute(() -> {
            if (LocalAccountData.isCurrent(session)) enqueueLocalLibrary();
        });
    }

    private void enqueueLocalLibrary() {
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
     * o se alcance el timeout. Retorna true si la cola se vaciÃƒÂ³ completamente.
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
