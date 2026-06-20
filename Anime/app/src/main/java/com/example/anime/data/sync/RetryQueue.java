package com.example.anime.data.sync;

import android.content.Context;
import android.util.Log;

import com.example.anime.data.local.AppDatabase;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.models.WatchedEpisode;
import com.example.anime.data.remote.FirestoreService;

import java.util.List;

/**
 * Cola de reintentos para operaciones de escritura en Firestore que fallaron.
 * 
 * Almacena las entidades que fallaron en sincronización y las reintenta
 * hasta 3 veces con backoff exponencial.
 */
public class RetryQueue {

    private static final String TAG = "RetryQueue";
    private static volatile RetryQueue INSTANCE;

    private final Context context;
    private final AppDatabase database;
    private final FirestoreService firestoreService;

    private RetryQueue(Context context) {
        this.context = context.getApplicationContext();
        this.database = AppDatabase.getInstance(context);
        this.firestoreService = FirestoreService.getInstance();
    }

    public static RetryQueue getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (RetryQueue.class) {
                if (INSTANCE == null) {
                    INSTANCE = new RetryQueue(context);
                }
            }
        }
        return INSTANCE;
    }

    /**
     * Procesa todos los episodios vistos pendientes de reintento.
     * Se llama desde SyncWorker o desde un timer periódico.
     */
    public void processRetryQueue() {
        List<WatchedEpisodeEntity> pending = database.watchedEpisodeDao().getPendingRetry();
        if (pending.isEmpty()) {
            Log.d(TAG, "No hay episodios pendientes de reintento");
            return;
        }

        Log.d(TAG, "Procesando " + pending.size() + " episodios pendientes de reintento...");

        for (WatchedEpisodeEntity entity : pending) {
            retrySingleWatchedEpisode(entity);
        }
    }

    private void retrySingleWatchedEpisode(WatchedEpisodeEntity entity) {
        if (entity.getUserId() == null || entity.getUserId().isEmpty()) {
            Log.w(TAG, "Episodio sin userId, saltando reintento: " + entity.getEpisodeUrl());
            return;
        }

        WatchedEpisode episode = new WatchedEpisode(
                entity.getEpisodeUrl(),
                entity.getAnimeDetailUrl(),
                entity.getEpisodeNumber(),
                entity.getUserId()
        );
        episode.setAnimeTitle(entity.getAnimeTitle());
        episode.setImageUrl(entity.getImageUrl());
        episode.setWatchedAt(entity.getWatchedAt());
        episode.setProgressMs(entity.getProgressMs());
        episode.setDurationMs(entity.getDurationMs());
        episode.setCompleted(entity.isCompleted());

        firestoreService.saveWatchedEpisode(episode)
                .addOnSuccessListener(aVoid -> {
                    Log.d(TAG, "Reintento exitoso para: " + entity.getEpisodeUrl());
                    entity.markSynced();
                    database.watchedEpisodeDao().markSynced(
                            entity.getEpisodeUrl(), System.currentTimeMillis());
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Reintento falló para: " + entity.getEpisodeUrl(), e);
                    entity.incrementRetry();
                    database.watchedEpisodeDao().markRetry(
                            entity.getEpisodeUrl(),
                            System.currentTimeMillis(),
                            e.getMessage() != null ? e.getMessage() : "Unknown error"
                    );
                });
    }

    /**
     * Cuenta cuántos elementos están pendientes de reintento.
     */
    public int countPending() {
        return database.watchedEpisodeDao().getPendingRetry().size();
    }
}